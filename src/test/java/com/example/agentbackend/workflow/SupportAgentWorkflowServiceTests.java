package com.example.agentbackend.workflow;

import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.domain.RunEventType;
import com.example.agentbackend.service.AgentRunQueryService;
import com.example.agentbackend.service.ToolApprovalService;
import com.example.agentbackend.tool.ToolPermissionDeniedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class SupportAgentWorkflowServiceTests {

    @Autowired
    private SupportAgentWorkflowService workflowService;

    @Autowired
    private AgentRunQueryService agentRunQueryService;

    @Autowired
    private ToolApprovalService toolApprovalService;

    @Test
    void runsSupportWorkflowForNormalOrder() {
        SupportAgentWorkflowResult result = workflowService.run(
                "tenant-a",
                "user-1",
                Set.of("order:read"),
                "Where is my order?",
                "10086"
        );

        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(result.agentRun().finalAnswer()).contains("订单 10086");
        assertThat(result.agentRun().finalAnswer()).contains("当前不需要创建客服工单");
        assertThat(result.nodes()).extracting(WorkflowNodeResult::nodeName)
                .containsExactly("support_intake", "order_lookup", "ticket_decision", "final_response");
        assertThat(result.agentRun().events()).extracting(event -> event.type())
                .contains(RunEventType.WORKFLOW_NODE_STARTED, RunEventType.WORKFLOW_NODE_COMPLETED);
        assertThat(result.agentRun().context()).containsEntry("workflow", "customer-support-v1");
        assertThat(agentRunQueryService.getRun(result.agentRun().id()).status()).isEqualTo(AgentRunStatus.COMPLETED);
    }

    @Test
    void pausesForHumanApprovalForExceptionOrderWhenTicketPermissionExists() {
        SupportAgentWorkflowResult result = workflowService.run(
                "tenant-a",
                "user-1",
                Set.of("order:read", "ticket:create"),
                "The delivery failed. Please help.",
                "10000"
        );

        assertThat(result.agentRun().status()).isEqualTo(AgentRunStatus.NEED_HUMAN_APPROVAL);
        assertThat(result.agentRun().finalAnswer()).contains("等待人工审批");
        assertThat(result.agentRun().toolCalls()).hasSize(1);
        assertThat(result.agentRun().toolCalls().get(0).toolName()).isEqualTo("create_support_ticket");
        WorkflowNodeResult decision = result.nodes().stream()
                .filter(node -> node.nodeName().equals("ticket_decision"))
                .findFirst()
                .orElseThrow();
        assertThat(decision.output())
                .containsEntry("ticketRecommended", true)
                .containsEntry("canCreateTicket", true)
                .containsEntry("action", "REQUEST_HUMAN_APPROVAL");
        @SuppressWarnings("unchecked")
        Map<String, Object> ticketDraft = (Map<String, Object>) decision.output().get("ticketDraft");
        assertThat(ticketDraft).containsEntry("orderId", "10000");
        assertThat(result.agentRun().context())
                .containsEntry("approvalType", "support_ticket_creation")
                .containsEntry("resumeFromNode", "approval_resume");
    }

    @Test
    void approvalResumesPausedSupportWorkflowAndCreatesTicket() {
        SupportAgentWorkflowResult result = workflowService.run(
                "tenant-a",
                "user-1",
                Set.of("order:read", "ticket:create"),
                "The delivery failed. Please help.",
                "10000"
        );

        var completedRun = toolApprovalService.approve(result.agentRun().id());

        assertThat(completedRun.status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(completedRun.finalAnswer())
                .contains("人工审批已通过")
                .contains("已创建客服工单")
                .contains("关联订单 10000");
        assertThat(completedRun.context())
                .containsEntry("approvalCompleted", true)
                .containsKey("approvalResult")
                .containsKey("finalTicketId");
        assertThat(completedRun.toolCalls()).hasSize(1);
        assertThat(completedRun.events()).extracting(event -> event.type())
                .contains(RunEventType.APPROVAL_REQUIRED, RunEventType.APPROVAL_GRANTED, RunEventType.TOOL_CALL_COMPLETED);
    }

    @Test
    void failsWhenOrderReadPermissionIsMissing() {
        assertThatThrownBy(() -> workflowService.run(
                "tenant-a",
                "user-1",
                Set.of(),
                "Where is my order?",
                "10086"
        ))
                .isInstanceOf(ToolPermissionDeniedException.class)
                .hasMessageContaining("order:read");

    }
}
