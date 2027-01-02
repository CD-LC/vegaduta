package com.agenticai.core.templates.usecase;

import com.agenticai.core.agents.core.AgentService;
import com.agenticai.core.agents.dto.AgentResponse;
import com.agenticai.core.agents.skills.SkillService;
import com.agenticai.core.audit.AuditLogService;
import com.agenticai.core.audit.AuditOutcome;
import com.agenticai.core.knowledge.Chunker;
import com.agenticai.core.knowledge.FeatureUnavailableException;
import com.agenticai.core.knowledge.KnowledgeCollectionService;
import com.agenticai.core.knowledge.KnowledgeDocument;
import com.agenticai.core.knowledge.KnowledgeDocumentService;
import com.agenticai.core.knowledge.KnowledgeDocumentStatus;
import com.agenticai.core.knowledge.KnowledgeDuplicateDocumentException;
import com.agenticai.core.knowledge.KnowledgeIngestionService;
import com.agenticai.core.knowledge.dto.KnowledgeCollectionCreateRequest;
import com.agenticai.core.security.TenantContext;
import com.agenticai.core.templates.TemplateSnapshotService;
import com.agenticai.core.workflow.WorkflowDefinition;
import com.agenticai.core.workflow.WorkflowService;
import com.agenticai.core.workflow.WorkflowStatus;
import com.agenticai.core.workflow.dto.WorkflowGraphDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Installs a use-case pack into the caller's workspace through the same services the console uses,
 * so plan limits, ownership and validation all apply. Every agent gets an allow-list holding only
 * knowledge search: none of them can send, pay or run anything.
 */
@Service
public class UseCaseService {

    /**
     * Pack agents get no tools: the workflow hands each one everything it needs. An empty
     * allow-list means every tool, so this names one that does not exist. With tools attached,
     * small local models are asked to answer as a JSON tool call and drop the reply format the pack
     * relies on.
     */
    static final Set<String> AGENT_TOOLS = Set.of("usecase:none");

    private final UseCaseCatalog catalog;
    private final AgentService agentService;
    private final ObjectProvider<SkillService> skills;
    private final WorkflowService workflowService;
    private final TemplateSnapshotService snapshotService;
    private final ObjectProvider<KnowledgeCollectionService> collections;
    private final ObjectProvider<KnowledgeDocumentService> documents;
    private final ObjectProvider<KnowledgeIngestionService> ingestion;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    public UseCaseService(
            UseCaseCatalog catalog,
            AgentService agentService,
            ObjectProvider<SkillService> skills,
            WorkflowService workflowService,
            TemplateSnapshotService snapshotService,
            ObjectProvider<KnowledgeCollectionService> collections,
            ObjectProvider<KnowledgeDocumentService> documents,
            ObjectProvider<KnowledgeIngestionService> ingestion,
            AuditLogService auditLogService,
            ObjectMapper objectMapper) {
        this.catalog = catalog;
        this.agentService = agentService;
        this.skills = skills;
        this.workflowService = workflowService;
        this.snapshotService = snapshotService;
        this.collections = collections;
        this.documents = documents;
        this.ingestion = ingestion;
        this.auditLogService = auditLogService;
        this.objectMapper = objectMapper;
    }

    /** What installing produced. {@code alreadyInstalled} means nothing new was created. */
    public record Installed(UUID workflowId, boolean alreadyInstalled) {}

    /**
     * Not one transaction: document ingestion commits on its own connection and must see the
     * collection. Instead every step reuses what an earlier attempt created, so installing again
     * finishes a half-done install.
     */
    public Installed install(UseCasePack pack) {
        for (WorkflowDefinition existing : workflowService.listAll()) {
            if (existing.getName().equals(pack.workflow().name())) {
                if (existing.getStatus() == WorkflowStatus.DRAFT) {
                    workflowService.update(
                            existing.getId(),
                            existing.getName(),
                            existing.getDescription(),
                            workflowService.graph(existing.getId()),
                            WorkflowStatus.ACTIVE);
                }
                return new Installed(existing.getId(), true);
            }
        }
        Map<String, String> placeholders = new LinkedHashMap<>();
        if (pack.knowledge() != null) {
            placeholders.put("@knowledge@", installKnowledge(pack.knowledge()).toString());
        }
        for (UseCasePack.PackAgent agent : pack.agents()) {
            placeholders.put("@agent:" + agent.ref() + "@", installAgent(agent).toString());
        }
        WorkflowGraphDto graph = graphOf(pack, placeholders);
        String name = pack.workflow().name();
        String description = pack.workflow().description();
        UUID workflowId = workflowService.create(name, description, graph).getId();
        workflowService.update(workflowId, name, description, graph, WorkflowStatus.ACTIVE);
        auditLogService.record(
                TenantContext.current().map(TenantContext::getSubject).orElse(null),
                "usecase.install",
                "workflow",
                workflowId.toString(),
                AuditOutcome.SUCCESS,
                "Installed use case '" + pack.id() + "'");
        return new Installed(workflowId, false);
    }

    /**
     * Pack id to workflow id for the packs already installed here, matched by name as {@link
     * #install} does. A draft is a half-done install, so it is left out and can be installed again.
     */
    public Map<String, UUID> installedWorkflows() {
        Map<String, UUID> byName = new LinkedHashMap<>();
        for (WorkflowDefinition workflow : workflowService.listAll()) {
            if (workflow.getStatus() != WorkflowStatus.DRAFT) {
                byName.putIfAbsent(workflow.getName(), workflow.getId());
            }
        }
        Map<String, UUID> installed = new LinkedHashMap<>();
        for (UseCasePack pack : catalog.all()) {
            UUID id = byName.get(pack.workflow().name());
            if (id != null) {
                installed.put(pack.id(), id);
            }
        }
        return installed;
    }

    WorkflowGraphDto graphOf(UseCasePack pack, Map<String, String> placeholders) {
        ObjectNode graph = objectMapper.createObjectNode();
        graph.set("nodes", pack.workflow().nodes());
        graph.set("edges", pack.workflow().edges());
        String json = graph.toString();
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            json = json.replace(entry.getKey(), entry.getValue());
        }
        try {
            return objectMapper.readValue(json, WorkflowGraphDto.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(
                    "Use-case pack " + pack.id() + " has an invalid graph", e);
        }
    }

    private UUID installAgent(UseCasePack.PackAgent agent) {
        ObjectNode design = objectMapper.createObjectNode();
        design.put("systemPrompt", agent.systemPrompt());
        design.put("providerName", "PLATFORM_HOSTED");
        design.put("maxTokens", agent.maxTokens());
        design.put("temperature", agent.temperature());
        design.put("knowledgeBaseEnabled", false);
        UUID id =
                agentService.listAll().stream()
                        .filter(a -> a.name().equals(agent.name()))
                        .map(AgentResponse::id)
                        .findFirst()
                        .orElseGet(
                                () ->
                                        agentService
                                                .create(
                                                        snapshotService.toAgentCreateRequest(
                                                                design.toString(), agent.name()))
                                                .id());
        agentService.setAllowedToolNames(id, AGENT_TOOLS);
        skills.ifAvailable(s -> s.setAgentSettings(id, false, Set.of()));
        return id;
    }

    private UUID installKnowledge(UseCasePack.Knowledge knowledge) {
        KnowledgeCollectionService collectionService = collections.getIfAvailable();
        KnowledgeDocumentService documentService = documents.getIfAvailable();
        KnowledgeIngestionService ingestionService = ingestion.getIfAvailable();
        if (collectionService == null || documentService == null || ingestionService == null) {
            throw new FeatureUnavailableException(
                    "This use case needs the knowledge base, which is not enabled on this deployment.");
        }
        UUID collectionId =
                collectionService.listAll().stream()
                        .filter(c -> c.name().equals(knowledge.name()))
                        .map(c -> c.id())
                        .findFirst()
                        .orElseGet(
                                () ->
                                        collectionService
                                                .create(
                                                        new KnowledgeCollectionCreateRequest(
                                                                knowledge.name(),
                                                                "Fictional sample documents",
                                                                null,
                                                                null,
                                                                null,
                                                                null,
                                                                null))
                                                .id());
        Chunker.Settings chunking = collectionService.resolveChunking(collectionId, null, null);
        for (UseCasePack.Document document : knowledge.documents()) {
            ingest(documentService, ingestionService, chunking, collectionId, document);
        }
        return collectionId;
    }

    private void ingest(
            KnowledgeDocumentService documentService,
            KnowledgeIngestionService ingestionService,
            Chunker.Settings chunking,
            UUID collectionId,
            UseCasePack.Document document) {
        byte[] content = document.content().getBytes(StandardCharsets.UTF_8);
        String hash = KnowledgeDocumentService.sha256Hex(content);
        try {
            documentService.requireNoDuplicate(collectionId, hash);
        } catch (KnowledgeDuplicateDocumentException alreadyThere) {
            return;
        }
        KnowledgeDocument row =
                documentService.create(
                        collectionId,
                        document.filename(),
                        content.length,
                        KnowledgeDocumentStatus.UPLOADED,
                        hash);
        try {
            ingestionService.ingestFile(
                    document.filename(),
                    content,
                    chunking.chunkSize(),
                    chunking.chunkOverlap(),
                    collectionId,
                    row.getId());
        } catch (RuntimeException e) {
            documentService.markFailed(row.getId(), e.getMessage());
            throw e;
        }
    }
}
