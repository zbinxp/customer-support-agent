package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.domain.ToolCallStatus;
import com.example.agentbackend.tool.ToolExecutionRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ToolApprovalServiceTests {

    @Autowired
    private ToolApprovalService toolApprovalService;

    @Test
    void requestsApprovalWithoutExecutingWriteTool() {
        AgentRun run = toolApprovalService.requestApproval(
                "create_support_ticket",
                supportTicketRequest(UUID.randomUUID())
        );

        assertThat(run.status()).isEqualTo(AgentRunStatus.NEED_HUMAN_APPROVAL);
        assertThat(run.toolCalls()).hasSize(1);
        assertThat(run.toolCalls().get(0).status()).isEqualTo(ToolCallStatus.WAITING_APPROVAL);
        assertThat(run.toolCalls().get(0).output()).isEmpty();
        assertThat(run.events())
                .extracting(event -> event.type().name())
                .containsExactly("APPROVAL_REQUIRED");
    }

    @Test
    void approvesAndExecutesWriteToolOnce() {
        UUID runId = UUID.randomUUID();
        AgentRun waitingRun = toolApprovalService.requestApproval(
                "create_support_ticket",
                supportTicketRequest(runId)
        );

        AgentRun completedRun = toolApprovalService.approve(waitingRun.id());
        AgentRun repeatedApprovalRun = toolApprovalService.approve(waitingRun.id());

        assertThat(completedRun.status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(completedRun.toolCalls()).hasSize(1);
        assertThat(completedRun.toolCalls().get(0).status()).isEqualTo(ToolCallStatus.SUCCEEDED);
        assertThat(completedRun.toolCalls().get(0).approvedAt()).isNotNull();
        assertThat(completedRun.toolCalls().get(0).completedAt()).isNotNull();
        assertThat(completedRun.toolCalls().get(0).output()).containsKey("result");
        assertThat(completedRun.events())
                .extracting(event -> event.type().name())
                .containsExactly(
                        "APPROVAL_REQUIRED",
                        "APPROVAL_GRANTED",
                        "TOOL_CALL_STARTED",
                        "TOOL_CALL_COMPLETED",
                        "RUN_COMPLETED"
                );

        assertThat(repeatedApprovalRun.id()).isEqualTo(completedRun.id());
        assertThat(repeatedApprovalRun.status()).isEqualTo(AgentRunStatus.COMPLETED);
        assertThat(repeatedApprovalRun.toolCalls()).hasSize(1);
        assertThat(repeatedApprovalRun.toolCalls().get(0).id()).isEqualTo(completedRun.toolCalls().get(0).id());
        assertThat(repeatedApprovalRun.toolCalls().get(0).status()).isEqualTo(ToolCallStatus.SUCCEEDED);
        assertThat(repeatedApprovalRun.events())
                .extracting(event -> event.type().name())
                .containsOnlyOnce("TOOL_CALL_COMPLETED");
    }

    @Test
    void rejectsApprovalRequestForReadOnlyTool() {
        assertThatThrownBy(() -> toolApprovalService.requestApproval(
                "search_order",
                new ToolExecutionRequest(
                        UUID.randomUUID(),
                        "tenant-a",
                        "user-1",
                        Set.of("order:read"),
                        Map.of("orderId", "10086")
                )
        ))
                .isInstanceOf(AgentRunStateException.class)
                .hasMessageContaining("Read-only tools do not require approval");
    }

    private ToolExecutionRequest supportTicketRequest(UUID runId) {
        return new ToolExecutionRequest(
                runId,
                "tenant-a",
                "user-1",
                Set.of("ticket:create"),
                Map.of(
                        "orderId", "10000",
                        "title", "Delivery exception",
                        "description", "Address verification failed"
                )
        );
    }
}
