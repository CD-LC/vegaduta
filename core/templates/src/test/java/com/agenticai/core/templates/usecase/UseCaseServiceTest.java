package com.agenticai.core.templates.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.agenticai.core.agents.core.AgentService;
import com.agenticai.core.audit.AuditLogService;
import com.agenticai.core.knowledge.FeatureUnavailableException;
import com.agenticai.core.templates.TemplateSnapshotService;
import com.agenticai.core.workflow.WorkflowService;
import com.agenticai.core.workflow.dto.WorkflowGraphDto;
import com.agenticai.core.workflow.dto.WorkflowNodeDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class UseCaseServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final UseCaseCatalog catalog = new UseCaseCatalog(mapper);
    private final WorkflowService workflows = mock(WorkflowService.class);
    private final UseCaseService service = service();

    @SuppressWarnings("unchecked")
    private UseCaseService service() {
        return new UseCaseService(
                catalog,
                mock(AgentService.class),
                mock(ObjectProvider.class),
                workflows,
                new TemplateSnapshotService(mapper),
                mock(ObjectProvider.class),
                mock(ObjectProvider.class),
                mock(ObjectProvider.class),
                mock(AuditLogService.class),
                mapper);
    }

    @Test
    void everyPackResolvesToAConnectedGraphThatSendsNothing() {
        assertThat(catalog.all())
                .extracting(UseCasePack::id)
                .containsExactlyElementsOf(UseCaseCatalog.IDS);
        for (UseCasePack pack : catalog.all()) {
            Map<String, String> ids = new HashMap<>();
            ids.put("@knowledge@", UUID.randomUUID().toString());
            pack.agents()
                    .forEach(a -> ids.put("@agent:" + a.ref() + "@", UUID.randomUUID().toString()));

            WorkflowGraphDto graph = service.graphOf(pack, ids);

            assertThat(mapper.valueToTree(graph).toString())
                    .as(pack.id())
                    .doesNotContain("@agent:", "@knowledge@");
            var nodeIds =
                    graph.nodes().stream().map(WorkflowNodeDto::id).collect(Collectors.toSet());
            assertThat(graph.edges())
                    .allSatisfy(e -> assertThat(nodeIds).contains(e.source(), e.target()));
            // Only reviewable results: no email/chat output, no tool, HTTP or code node.
            assertThat(graph.nodes())
                    .noneMatch(
                            n ->
                                    List.of("tool", "http", "code", "bulk_email", "device_control")
                                            .contains(n.type()));
            assertThat(graph.nodes())
                    .filteredOn(n -> n.type().equals("output"))
                    .allMatch(n -> "log".equals(n.config().get("channel")));
            // Every approval waits for a person whatever the workspace's approval policy says.
            assertThat(graph.nodes())
                    .filteredOn(n -> n.type().equals("approval"))
                    .isNotEmpty()
                    .allMatch(n -> Boolean.TRUE.equals(n.config().get("requireHuman")));
            assertThat(pack.samples()).as(pack.id()).isNotEmpty();
            assertThat(pack.disclaimer()).contains("fictional");
        }
    }

    @Test
    void aPackNeedingKnowledgeFailsClearlyWhenTheKnowledgeBaseIsOff() {
        when(workflows.listAll()).thenReturn(List.of());
        when(workflows.create(any(), any(), any()))
                .thenThrow(new AssertionError("must not get this far"));

        assertThatThrownBy(() -> service.install(catalog.find("support-resolution").orElseThrow()))
                .isInstanceOf(FeatureUnavailableException.class)
                .hasMessageContaining("knowledge base");
    }
}
