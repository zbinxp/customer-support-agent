package com.example.agentbackend.service;

import com.example.agentbackend.domain.AuditLog;
import com.example.agentbackend.tool.ToolApprovalRequiredException;
import com.example.agentbackend.tool.ToolExecutionRequest;
import com.example.agentbackend.tool.ToolPermissionDeniedException;
import com.example.agentbackend.tool.ToolRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class AuditLogServiceTests {

    @Autowired
    private ToolRegistry toolRegistry;

    @Autowired
    private AuditLogService auditLogService;

    @Test
    void recordsSuccessfulToolExecutionWithSanitizedOutput() {
        UUID runId = UUID.randomUUID();

        toolRegistry.execute("get_current_user", new ToolExecutionRequest(
                runId,
                "tenant-a",
                "user-1",
                Set.of("user:read:self"),
                Map.of()
        ));

        List<AuditLog> logs = auditLogService.findByRunId(runId);
        assertThat(logs).hasSize(1);
        AuditLog log = logs.get(0);
        assertThat(log.userId()).isEqualTo("user-1");
        assertThat(log.resourceType()).isEqualTo("TOOL");
        assertThat(log.resourceId()).isEqualTo("get_current_user");
        assertThat(log.status()).isEqualTo("SUCCEEDED");
        assertThat(log.details()).containsEntry("toolName", "get_current_user");
        assertThat(log.details()).containsEntry("riskLevel", "READ_ONLY");
        assertThat(log.details().toString()).doesNotContain("demo.user@example.com");
        assertThat(log.details().toString()).contains("email=***");
    }

    @Test
    void recordsPermissionDeniedToolExecution() {
        UUID runId = UUID.randomUUID();

        assertThatThrownBy(() -> toolRegistry.execute("search_order", new ToolExecutionRequest(
                runId,
                "tenant-a",
                "user-1",
                Set.of(),
                Map.of("orderId", "10086")
        )))
                .isInstanceOf(ToolPermissionDeniedException.class);

        List<AuditLog> logs = auditLogService.findByRunId(runId);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).status()).isEqualTo("PERMISSION_DENIED");
        assertThat(logs.get(0).details().toString()).contains("order:read");
    }

    @Test
    void recordsApprovalRequiredWhenWriteToolIsDirectlyExecuted() {
        UUID runId = UUID.randomUUID();

        assertThatThrownBy(() -> toolRegistry.execute("create_support_ticket", new ToolExecutionRequest(
                runId,
                "tenant-a",
                "user-1",
                Set.of("ticket:create"),
                Map.of(
                        "orderId", "10000",
                        "title", "Delivery exception",
                        "description", "Address verification failed",
                        "customerEmail", "customer@example.com"
                )
        )))
                .isInstanceOf(ToolApprovalRequiredException.class);

        List<AuditLog> logs = auditLogService.findByRunId(runId);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).status()).isEqualTo("APPROVAL_REQUIRED");
        assertThat(logs.get(0).details().toString()).doesNotContain("customer@example.com");
        assertThat(logs.get(0).details().toString()).contains("customerEmail=***");
    }
}
