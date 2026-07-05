package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.domain.RunEventType;
import com.example.agentbackend.domain.ToolCallStatus;
import com.example.agentbackend.tool.ToolExecutionRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "agent.approval.timeout=PT0S")
class ToolApprovalTimeoutTests {

    @Autowired
    private ToolApprovalService toolApprovalService;

    @Test
    void timedOutApprovalDoesNotExecuteWriteTool() {
        AgentRun waitingRun = toolApprovalService.requestApproval(
                "create_support_ticket",
                new ToolExecutionRequest(
                        UUID.randomUUID(),
                        "tenant-a",
                        "user-1",
                        Set.of("ticket:create"),
                        Map.of(
                                "orderId", "10000",
                                "title", "Delivery exception",
                                "description", "Address verification failed"
                        )
                )
        );

        AgentRun timedOutRun = toolApprovalService.approve(waitingRun.id());

        assertThat(timedOutRun.status()).isEqualTo(AgentRunStatus.FAILED);
        assertThat(timedOutRun.finalAnswer()).contains("审批已超时");
        assertThat(timedOutRun.toolCalls()).hasSize(1);
        assertThat(timedOutRun.toolCalls().get(0).status()).isEqualTo(ToolCallStatus.FAILED);
        assertThat(timedOutRun.toolCalls().get(0).errorMessage()).isEqualTo("approval_timeout");
        assertThat(timedOutRun.toolCalls().get(0).output()).isEmpty();
        assertThat(timedOutRun.context())
                .containsEntry("approvalTimedOut", true)
                .containsEntry("approvalTimeout", "PT0S");
        assertThat(timedOutRun.events()).extracting(event -> event.type())
                .contains(RunEventType.APPROVAL_REQUIRED, RunEventType.RUN_FAILED)
                .doesNotContain(RunEventType.TOOL_CALL_COMPLETED);
    }
}
