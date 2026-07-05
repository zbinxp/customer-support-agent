package com.example.agentbackend.workflow.support;

import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.service.AgentMetricsService;
import com.example.agentbackend.store.InMemoryAgentRunStore;
import com.example.agentbackend.tool.ToolTimeoutException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SupportAgentOrchestratorFailureUnitTests {

    @Test
    void toolTimeoutReturnsStableResponse() {
        SupportIntentAnalysisService intentAnalysisService = mock(SupportIntentAnalysisService.class);
        WorkflowRouter workflowRouter = mock(WorkflowRouter.class);
        InMemoryAgentRunStore agentRunStore = new InMemoryAgentRunStore();
        SupportAgentOrchestrator orchestrator = new SupportAgentOrchestrator(
                intentAnalysisService,
                workflowRouter,
                agentRunStore,
                new InMemoryChildWorkflowExecutionStore(),
                mock(AgentMetricsService.class)
        );

        SupportIntent intent = new SupportIntent(
                SupportIntentType.ORDER_STATUS,
                0.95,
                Map.of("orderId", "10086"),
                "test_intent"
        );
        when(intentAnalysisService.analyze(any())).thenReturn(new SupportIntentAnalysisService.IntentAnalysisResult(
                List.of(intent),
                Map.of("modelAttempts", 1),
                false
        ));
        when(workflowRouter.route(any())).thenReturn(new TimeoutWorkflow());

        SupportAgentResult result = orchestrator.run(new SupportAgentRequest(
                "tenant-a",
                "user-1",
                UUID.randomUUID(),
                "Where is my order 10086?",
                Map.of("orderId", "10086"),
                Set.of("order:read")
        ));

        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.FAILED);
        assertThat(result.workflow()).isEqualTo("failed");
        assertThat(result.agentRun().finalAnswer()).contains("订单查询工具响应超时");
        assertThat(result.childExecutions()).isEmpty();

        @SuppressWarnings("unchecked")
        Map<String, Object> facts = (Map<String, Object>) result.agentRun().context().get("facts");
        assertThat(facts)
                .containsEntry("failureType", "TOOL_TIMEOUT")
                .containsEntry("recoverable", true)
                .containsKey("failureMessage");
        assertThat(agentRunStore.findById(result.agentRun().id()))
                .hasValueSatisfying(saved -> assertThat(saved.status()).isEqualTo(AgentRunStatus.FAILED));
    }

    private static class TimeoutWorkflow implements SupportWorkflow {
        @Override
        public String name() {
            return "timeout-workflow";
        }

        @Override
        public boolean supports(SupportIntent intent) {
            return true;
        }

        @Override
        public WorkflowExecutionResult execute(SupportAgentContext context, SupportIntent intent) {
            throw new ToolTimeoutException("search_order", 3_000);
        }
    }
}
