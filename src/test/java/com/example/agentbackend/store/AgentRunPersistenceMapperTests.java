package com.example.agentbackend.store;

import com.example.agentbackend.config.JacksonConfig;
import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.domain.RunEvent;
import com.example.agentbackend.domain.RunEventType;
import com.example.agentbackend.domain.ToolCall;
import com.example.agentbackend.domain.ToolCallStatus;
import com.example.agentbackend.domain.ToolRiskLevel;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRunPersistenceMapperTests {

    private final ObjectMapper objectMapper = new JacksonConfig().objectMapper();
    private final AgentRunPersistenceMapper mapper = new AgentRunPersistenceMapper(objectMapper);

    @Test
    void serializesAndRestoresWorkflowRunState() {
        UUID runId = UUID.randomUUID();
        ToolCall pendingCall = new ToolCall(
                UUID.randomUUID(),
                runId,
                "create_support_ticket",
                ToolRiskLevel.WRITE_REQUIRES_APPROVAL,
                ToolCallStatus.WAITING_APPROVAL,
                Map.of("orderId", "10000", "title", "Delivery exception"),
                Map.of(),
                null,
                Instant.parse("2026-07-04T05:00:00Z"),
                null,
                null
        );
        RunEvent event = new RunEvent(
                UUID.randomUUID(),
                runId,
                RunEventType.APPROVAL_REQUIRED,
                "Support workflow paused for human approval",
                Map.of("workflow", "customer-support-v1"),
                Instant.parse("2026-07-04T05:00:01Z")
        );
        ModelUsage usage = new ModelUsage("workflow", "customer-support-v1", 0, 10, 25);
        Map<String, Object> context = Map.of(
                "workflow", "customer-support-v1",
                "approvalType", "support_ticket_creation",
                "permissions", List.of("order:read", "ticket:create")
        );

        String contextJson = mapper.toJson(context);
        String toolCallsJson = mapper.toJson(List.of(pendingCall));
        String eventsJson = mapper.toJson(List.of(event));
        String usageJson = mapper.toJson(usage);

        assertThat(mapper.contextFromJson(contextJson))
                .containsEntry("workflow", "customer-support-v1")
                .containsEntry("approvalType", "support_ticket_creation");
        assertThat(mapper.toolCallsFromJson(toolCallsJson))
                .singleElement()
                .satisfies(toolCall -> {
                    assertThat(toolCall.runId()).isEqualTo(runId);
                    assertThat(toolCall.toolName()).isEqualTo("create_support_ticket");
                    assertThat(toolCall.status()).isEqualTo(ToolCallStatus.WAITING_APPROVAL);
                    assertThat(toolCall.input()).containsEntry("orderId", "10000");
                });
        assertThat(mapper.eventsFromJson(eventsJson))
                .singleElement()
                .satisfies(runEvent -> {
                    assertThat(runEvent.runId()).isEqualTo(runId);
                    assertThat(runEvent.type()).isEqualTo(RunEventType.APPROVAL_REQUIRED);
                    assertThat(runEvent.payload()).containsEntry("workflow", "customer-support-v1");
                });
        assertThat(mapper.usageFromJson(usageJson)).isEqualTo(usage);
    }

    @Test
    void handlesBlankJsonDefaults() {
        assertThat(mapper.contextFromJson("")).isEmpty();
        assertThat(mapper.toolCallsFromJson("")).isEmpty();
        assertThat(mapper.eventsFromJson("")).isEmpty();
        assertThat(mapper.usageFromJson("")).isNull();
    }
}
