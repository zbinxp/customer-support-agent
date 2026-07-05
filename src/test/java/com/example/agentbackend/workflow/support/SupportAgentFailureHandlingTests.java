package com.example.agentbackend.workflow.support;

import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.service.AgentRunQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class SupportAgentFailureHandlingTests {

    @Autowired
    private SupportAgentOrchestrator orchestrator;

    @Autowired
    private AgentRunQueryService agentRunQueryService;

    @Test
    void permissionFailureReturnsStableResponseAndDoesNotRequestApproval() {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-a",
                "user-1",
                UUID.randomUUID(),
                "Where is my order 10086?",
                Map.of("orderId", "10086"),
                Set.of()
        ));

        assertFailure(result, "PERMISSION_DENIED", "不会尝试绕过权限");
        assertThat(result.agentRun().toolCalls()).isEmpty();
        assertThat(result.agentRun().context().get("intentTrace").toString())
                .contains("modelAttempts");
    }

    @Test
    void missingOrderIdReturnsStableInvalidRequestResponse() {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-a",
                "user-1",
                UUID.randomUUID(),
                "Where is my order?",
                Map.of(),
                Set.of("order:read")
        ));

        assertFailure(result, "INVALID_REQUEST", "请求信息不完整");
    }

    @Test
    void lowConfidenceRequestReturnsClarificationInsteadOfFailure() {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-a",
                "user-1",
                UUID.randomUUID(),
                "hello",
                Map.of(),
                Set.of()
        ));

        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(result.workflow()).isEqualTo("clarification-workflow");
        assertThat(result.agentRun().finalAnswer()).contains("请补充");
    }

    @Test
    void policyKnowledgeBaseMissingReturnsStableFallback() {
        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-without-policy-kb-day20",
                "user-1",
                UUID.randomUUID(),
                "What is the warranty policy?",
                Map.of(),
                Set.of()
        ));

        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(result.workflow()).isEqualTo("policy-rag-workflow");
        assertThat(result.agentRun().finalAnswer()).contains("还没有配置政策知识库");
        assertThat(result.agentRun().context().get("retrievalTrace").toString())
                .contains("policy_knowledge_base_not_configured");
    }

    @SuppressWarnings("unchecked")
    private void assertFailure(SupportAgentResult result, String failureType, String answerText) {
        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.FAILED);
        assertThat(result.workflow()).isEqualTo("failed");
        assertThat(result.agentRun().finalAnswer()).contains(answerText);
        Map<String, Object> facts = (Map<String, Object>) result.agentRun().context().get("facts");
        assertThat(facts)
                .containsEntry("failureType", failureType)
                .containsKey("failureMessage");
        assertThat(agentRunQueryService.getRun(result.agentRun().id()).status()).isEqualTo(AgentRunStatus.FAILED);
    }
}
