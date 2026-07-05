package com.example.agentbackend.workflow.support;

import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.domain.KnowledgeBase;
import com.example.agentbackend.rag.service.DocumentImportResult;
import com.example.agentbackend.rag.service.KnowledgeBaseService;
import com.example.agentbackend.service.AgentRunQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class SupportAgentOrchestratorTests {

    @Autowired
    private SupportAgentOrchestrator orchestrator;

    @Autowired
    private AgentRunQueryService agentRunQueryService;

    @Autowired
    private ChildWorkflowExecutionStore childWorkflowExecutionStore;

    @Autowired
    private TenantKnowledgeBaseConfigStore tenantKnowledgeBaseConfigStore;

    @Autowired
    private KnowledgeBaseService knowledgeBaseService;

    @Test
    void routesOrderStatusAndPersistsIntentWorkflowNodesAndChildExecution() {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-a",
                "user-1",
                UUID.randomUUID(),
                "Where is my order 10086?",
                Map.of("orderId", "10086"),
                Set.of("order:read")
        ));

        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(result.intents()).extracting(SupportIntent::type)
                .containsExactly(SupportIntentType.ORDER_STATUS);
        assertThat(result.workflow()).isEqualTo("order-status-workflow");
        assertThat(result.nodes()).extracting(node -> node.nodeName())
                .containsExactly("support_intake", "order_lookup", "order_status_response");

        var persistedRun = agentRunQueryService.getRun(result.agentRun().id());
        assertThat(persistedRun.context())
                .containsKeys("intent", "intentTrace", "workflow", "nodes", "childWorkflowExecutions")
                .containsEntry("workflow", "order-status-workflow");
        assertThat(childWorkflowExecutionStore.findByParentRunId(result.agentRun().id()))
                .hasSize(1)
                .first()
                .extracting(ChildWorkflowExecution::intentType)
                .isEqualTo(SupportIntentType.ORDER_STATUS);
    }

    @Test
    void supportsRequiredIntentTypesWithRuleFallbackWhenStubModelIsNotJson() {
        assertIntent("tenant-a", "The delivery failed for order 10000", Map.of("orderId", "10000"), SupportIntentType.LOGISTICS_ISSUE);
        assertIntent("tenant-b", "Can I get a refund for order 10086?", Map.of("orderId", "10086"), SupportIntentType.REFUND_RETURN);
        assertIntent("tenant-c", "What is the warranty policy?", Map.of(), SupportIntentType.POLICY_QA);
        assertIntent("tenant-d", "Where is order 10086?", Map.of("orderId", "10086"), SupportIntentType.ORDER_STATUS);
    }

    @Test
    void lowConfidenceRequestReturnsClarificationAndTrace() {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-low-confidence",
                "user-1",
                UUID.randomUUID(),
                "hello",
                Map.of(),
                Set.of()
        ));

        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(result.agentRun().finalAnswer()).contains("请补充");
        assertThat(result.agentRun().context())
                .containsEntry("workflow", "clarification-workflow")
                .containsKey("intentTrace");
    }

    @Test
    void policyWorkflowFallsBackWhenTenantKnowledgeBaseIsNotConfigured() {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-without-policy-kb",
                "user-1",
                UUID.randomUUID(),
                "What is the warranty policy?",
                Map.of(),
                Set.of()
        ));

        assertThat(result.workflow()).isEqualTo("policy-rag-workflow");
        assertThat(result.agentRun().finalAnswer()).contains("还没有配置政策知识库");
        assertThat(result.agentRun().context())
                .containsKey("retrievalTrace");
        assertThat(result.nodes()).extracting(node -> node.nodeName())
                .containsExactly("policy_knowledge_base_config");
    }

    @Test
    void policyWorkflowUsesTenantKnowledgeBaseConfigAndReturnsCitations() {
        String tenantId = "tenant-policy-" + UUID.randomUUID();
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                tenantId,
                "Policy KB",
                "Policy test",
                Map.of()
        );
        DocumentImportResult imported = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                tenantId,
                "Warranty Policy",
                DocumentSourceType.TEXT,
                "memory://warranty",
                "Warranty claims can be submitted within 30 days with the original order number.",
                200,
                20,
                Map.of("purpose", "POLICY_QA")
        );
        knowledgeBaseService.embedDocumentChunks(imported.document().id());
        Instant now = Instant.now();
        tenantKnowledgeBaseConfigStore.save(new TenantKnowledgeBaseConfig(
                UUID.randomUUID(),
                tenantId,
                TenantKnowledgeBaseResolver.POLICY_QA_PURPOSE,
                knowledgeBase.id(),
                true,
                Map.of(),
                now,
                now
        ));

        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                tenantId,
                "user-1",
                UUID.randomUUID(),
                "What is the warranty policy?",
                Map.of(),
                Set.of()
        ));

        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(result.agentRun().finalAnswer()).contains("Warranty claims");
        assertThat(result.agentRun().context())
                .containsKey("retrievalTrace");
        assertThat(result.agentRun().context().get("facts").toString())
                .contains("citations");
        assertThat(result.nodes().get(result.nodes().size() - 1).output().get("citations").toString())
                .contains("documentId");
    }

    @Test
    void multiIntentRequestCreatesOrderedChildExecutionsAndConcatenatesAnswers() {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-multi",
                "user-1",
                UUID.randomUUID(),
                "Can I get a refund for order 10086 and where is order 10086?",
                Map.of("orderId", "10086"),
                Set.of("order:read")
        ));

        assertThat(result.childExecutions()).hasSize(2);
        assertThat(result.childExecutions()).extracting(ChildWorkflowExecution::sequenceIndex)
                .containsExactly(0, 1);
        assertThat(result.childExecutions()).extracting(ChildWorkflowExecution::intentType)
                .containsExactly(SupportIntentType.REFUND_RETURN, SupportIntentType.ORDER_STATUS);
        assertThat(result.agentRun().finalAnswer())
                .contains("退款/退货申请")
                .contains("订单 10086 当前状态");
    }

    private void assertIntent(
            String tenantId,
            String message,
            Map<String, Object> slots,
            SupportIntentType expectedIntent
    ) {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                tenantId,
                "user-1",
                UUID.randomUUID(),
                message,
                slots,
                Set.of("order:read")
        ));
        assertThat(result.intents()).extracting(SupportIntent::type)
                .contains(expectedIntent);
        assertThat(result.agentRun().context()).containsKey("intentTrace");
    }
}
