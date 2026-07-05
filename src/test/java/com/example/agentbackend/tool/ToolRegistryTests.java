package com.example.agentbackend.tool;

import com.example.agentbackend.domain.ToolRiskLevel;
import com.example.agentbackend.tool.builtin.GetCurrentUserTool;
import com.example.agentbackend.tool.builtin.SearchOrderTool;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ToolRegistryTests {

    @Autowired
    private ToolRegistry toolRegistry;

    @Test
    void registersBuiltinTools() {
        assertThat(toolRegistry.listTools())
                .extracting(ToolDefinition::name)
                .containsExactly("create_support_ticket", "get_current_user", "search_order");
    }

    @Test
    void executesGetCurrentUserTool() {
        ToolExecutionResult result = toolRegistry.execute(
                "get_current_user",
                request(Set.of("user:read:self"), Map.of())
        );

        assertThat(result.toolName()).isEqualTo("get_current_user");
        assertThat(result.riskLevel()).isEqualTo(ToolRiskLevel.READ_ONLY);
        assertThat(result.output()).isInstanceOf(GetCurrentUserTool.Output.class);

        GetCurrentUserTool.Output output = (GetCurrentUserTool.Output) result.output();
        assertThat(output.userId()).isEqualTo("user-1");
        assertThat(output.tenantId()).isEqualTo("tenant-a");
        assertThat(output.email()).isEqualTo("demo.user@example.com");
        assertThat(output.permissions()).contains("user:read:self");
    }

    @Test
    void executesSearchOrderTool() {
        ToolExecutionResult result = toolRegistry.execute(
                "search_order",
                request(Set.of("order:read"), Map.of("orderId", "10086"))
        );

        assertThat(result.toolName()).isEqualTo("search_order");
        assertThat(result.riskLevel()).isEqualTo(ToolRiskLevel.READ_ONLY);
        assertThat(result.output()).isInstanceOf(SearchOrderTool.Output.class);

        SearchOrderTool.Output output = (SearchOrderTool.Output) result.output();
        assertThat(output.orderId()).isEqualTo("10086");
        assertThat(output.status()).isEqualTo("IN_TRANSIT");
        assertThat(output.summary()).contains("Delayed by weather");
        assertThat(output.supportTicketRecommended()).isFalse();
    }

    @Test
    void returnsNotFoundForUnknownTool() {
        assertThatThrownBy(() -> toolRegistry.execute(
                "missing_tool",
                request(Set.of(), Map.of())
        ))
                .isInstanceOf(ToolNotFoundException.class)
                .hasMessageContaining("missing_tool");
    }

    @Test
    void rejectsExecutionWhenPermissionIsMissing() {
        assertThatThrownBy(() -> toolRegistry.execute(
                "search_order",
                request(Set.of(), Map.of("orderId", "10086"))
        ))
                .isInstanceOf(ToolPermissionDeniedException.class)
                .hasMessageContaining("order:read");
    }

    @Test
    void validatesToolInputBeforeExecution() {
        assertThatThrownBy(() -> toolRegistry.execute(
                "search_order",
                request(Set.of("order:read"), Map.of("orderId", ""))
        ))
                .isInstanceOf(ToolExecutionException.class)
                .hasMessageContaining("orderId")
                .hasMessageContaining("must not be blank");
    }

    @Test
    void agentCanInvokeToolThroughRegistryContract() {
        UUID runId = UUID.randomUUID();

        ToolExecutionResult result = toolRegistry.execute(
                "search_order",
                new ToolExecutionRequest(
                        runId,
                        "tenant-a",
                        "agent-user",
                        Set.of("order:read"),
                        Map.of("orderId", "10000")
                )
        );

        SearchOrderTool.Output output = (SearchOrderTool.Output) result.output();
        assertThat(result.toolName()).isEqualTo("search_order");
        assertThat(output.status()).isEqualTo("EXCEPTION");
        assertThat(output.supportTicketRecommended()).isTrue();
    }

    @Test
    void rejectsDirectExecutionForWriteTool() {
        assertThatThrownBy(() -> toolRegistry.execute(
                "create_support_ticket",
                request(Set.of("ticket:create"), Map.of(
                        "orderId", "10000",
                        "title", "Delivery exception",
                        "description", "Address verification failed"
                ))
        ))
                .isInstanceOf(ToolApprovalRequiredException.class)
                .hasMessageContaining("create_support_ticket");
    }

    private ToolExecutionRequest request(Set<String> permissions, Map<String, Object> input) {
        return new ToolExecutionRequest(
                UUID.randomUUID(),
                "tenant-a",
                "user-1",
                permissions,
                input
        );
    }
}
