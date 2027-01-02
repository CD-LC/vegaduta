package com.agenticai.core.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.agenticai.core.approval.HumanApprovalGateService;
import com.agenticai.core.security.AccountType;
import com.agenticai.core.security.ExperienceMode;
import com.agenticai.core.security.TenantContext;
import com.agenticai.core.security.TenantPlan;
import com.agenticai.core.templates.usecase.UseCaseCatalog;
import com.agenticai.core.templates.usecase.UseCasePack;
import com.agenticai.core.templates.usecase.UseCaseService;
import com.agenticai.core.tenancy.Tenant;
import com.agenticai.core.tenancy.TenantMigrationService;
import com.agenticai.core.tenancy.TenantRepository;
import com.agenticai.core.workflow.WorkflowService;
import com.agenticai.core.workflow.dto.WorkflowRunResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Installs each shipped use case into a new tenant and runs its sample inputs end to end, approving
 * where the workflow stops for a person.
 *
 * <p>By default the model is {@link UseCaseMockModel} (scripted, so branches are asserted). To run
 * against a real OpenAI-compatible model pass {@code -Dusecase.llm.base-url=http://localhost:11434
 * -Dusecase.llm.model=<name>}; branches then depend on the model and are printed, not asserted.
 * Embeddings are always the mock's.
 */
@Tag("integration")
class UseCasePacksIT extends AbstractContextIT {

    private static final String SCHEMA = "tenant_it_usecases";
    private static final UseCaseMockModel MOCK = UseCaseMockModel.start();
    private static final String REAL_URL = System.getProperty("usecase.llm.base-url");
    private static final String MODEL = System.getProperty("usecase.llm.model", "mock-model");

    @DynamicPropertySource
    static void models(DynamicPropertyRegistry registry) {
        // The model servers here are on this machine; the SSRF guard needs them named.
        registry.add("app.security.outbound.allowed-private-hosts", () -> "127.0.0.1,localhost");
        registry.add("app.local-llm.bootstrap.enabled", () -> "true");
        registry.add(
                "app.local-llm.bootstrap.base-url", () -> REAL_URL != null ? REAL_URL : MOCK.url());
        registry.add("app.local-llm.bootstrap.model", () -> MODEL);
        registry.add("app.local-llm.bootstrap.retry-delay-ms", () -> "500");
        registry.add("app.embeddings.provider", () -> "openai-compatible");
        registry.add("app.embeddings.base-url", () -> MOCK.url() + "/v1");
        registry.add("app.embeddings.model", () -> "mock-embeddings");
    }

    @Autowired private TenantRepository tenants;
    @Autowired private TenantMigrationService migrations;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UseCaseCatalog catalog;
    @Autowired private UseCaseService useCases;
    @Autowired private WorkflowService workflows;
    @Autowired private HumanApprovalGateService approvals;

    @BeforeEach
    void newTenant() throws InterruptedException {
        if (tenants.findBySchemaName(SCHEMA).isEmpty()) {
            Tenant tenant =
                    new Tenant(
                            SCHEMA,
                            TenantPlan.FREE,
                            SCHEMA,
                            "agentic-ai",
                            AccountType.B2C,
                            ExperienceMode.SIMPLE);
            tenant.markActive();
            tenants.save(tenant);
        }
        assertThat(migrations.migrateAllActiveTenants()).as("schemas that failed").isEmpty();
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (jdbc.queryForObject(
                        "SELECT count(*) FROM control_plane.platform_hosted_llm_provider WHERE model = ?",
                        Integer.class,
                        MODEL)
                == 0) {
            assertThat(Instant.now()).as("local model pool row registered").isBefore(deadline);
            Thread.sleep(250);
        }
        TenantContext.set(TenantContext.of(SCHEMA, "it-user", Set.of()));
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void supportResolutionAnswersOrEscalates() {
        UUID workflowId = install("support-resolution");
        Result answered = run(workflowId, "support-resolution", "answerable");
        Result escalated = run(workflowId, "support-resolution", "escalation");
        if (REAL_URL == null) {
            assertThat(answered.approvals()).isZero();
            assertThat(answered.trace()).contains("Draft reply (not sent)", "warranty.md");
            assertThat(escalated.approvals()).isOne();
            assertThat(escalated.trace()).contains("Escalation note (not sent)");
        }
    }

    @Test
    void leadQualificationDraftsOnlyForGoodFitsAndWaitsForApproval() {
        UUID workflowId = install("lead-qualification");
        Result good = run(workflowId, "lead-qualification", "good-fit");
        Result poor = run(workflowId, "lead-qualification", "poor-fit");
        if (REAL_URL == null) {
            assertThat(good.approvals()).isOne();
            assertThat(good.trace()).contains("Approved draft (not sent)", "The Larkfield team");
            assertThat(poor.approvals()).isZero();
            assertThat(poor.trace()).doesNotContain("The Larkfield team");
        }
    }

    @Test
    void invoiceProcessingChecksTheArithmeticAndAlwaysAsks() {
        UUID workflowId = install("invoice-approval");
        Result clean = run(workflowId, "invoice-approval", "clean");
        Result mismatch = run(workflowId, "invoice-approval", "mismatch");
        assertThat(clean.approvals()).isOne();
        assertThat(mismatch.approvals()).isOne();
        if (REAL_URL == null) {
            assertThat(clean.trace()).contains("RECOMMEND: APPROVE", "Approved (no payment made)");
            assertThat(mismatch.trace()).contains("Reviewed mismatch").doesNotContain("RECOMMEND");
        }
    }

    @Test
    void incidentTriageSuggestsAndWaitsForAnEngineer() {
        UUID workflowId = install("incident-triage");
        Result triage = run(workflowId, "incident-triage", "pool-exhausted");
        assertThat(triage.approvals()).isOne();
        if (REAL_URL == null) {
            assertThat(triage.trace())
                    .contains("SEVERITY: SEV1", "Triage report (nothing executed)");
        }
    }

    @Test
    void admissionsHelpdeskAnswersFromTheProspectusAndAsksBeforeActing() {
        UUID workflowId = install("admissions-helpdesk");
        Result question = run(workflowId, "admissions-helpdesk", "kannada-fee");
        Result request = run(workflowId, "admissions-helpdesk", "visit-request");
        if (REAL_URL == null) {
            assertThat(question.approvals()).isZero();
            assertThat(question.trace()).contains("Answer (not sent)", "courses-and-fees.md");
            assertThat(request.approvals()).isOne();
            assertThat(request.trace()).contains("Approved action (not executed)");
        }
    }

    private UUID install(String id) {
        UseCasePack pack = catalog.find(id).orElseThrow();
        UseCaseService.Installed first = useCases.install(pack);
        UseCaseService.Installed again = useCases.install(pack);
        assertThat(again.alreadyInstalled()).isTrue();
        assertThat(again.workflowId()).isEqualTo(first.workflowId());
        return first.workflowId();
    }

    private record Result(int approvals, String trace) {}

    /** Run one sample; approve whatever it asks for; return what happened. */
    private Result run(UUID workflowId, String packId, String sampleId) {
        String input =
                catalog.find(packId).orElseThrow().samples().stream()
                        .filter(s -> s.id().equals(sampleId))
                        .findFirst()
                        .orElseThrow()
                        .input();
        WorkflowRunResponse response = workflows.run(workflowId, input, "it-user");
        int approved = 0;
        String status = response.status().name();
        while (status.equals("AWAITING_APPROVAL") && approved < 3) {
            List<UUID> pending =
                    jdbc.queryForList(
                            "SELECT id FROM "
                                    + SCHEMA
                                    + ".approval_request WHERE status = 'PENDING'",
                            UUID.class);
            assertThat(pending).hasSize(1);
            approvals.approve(pending.get(0), "it-approver");
            approved++;
            status = String.valueOf(row(response.id()).get("status"));
        }
        String trace = String.valueOf(row(response.id()).get("trace_json"));
        System.out.printf(
                "USECASE %s/%s model=%s approvals=%d status=%s%n%s%n",
                packId, sampleId, MODEL, approved, status, trace);
        assertThat(status).as(trace).isEqualTo("COMPLETED");
        // A guardrail refusal completes the run too, so it has to be looked for.
        assertThat(trace).doesNotContain("Auto-approved", "prompt injection or jailbreak");
        return new Result(approved, trace);
    }

    private Map<String, Object> row(UUID runId) {
        return jdbc.queryForMap("SELECT * FROM " + SCHEMA + ".workflow_run WHERE id = ?", runId);
    }
}
