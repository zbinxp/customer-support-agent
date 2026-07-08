package com.example.agentbackend.service;

import com.example.agentbackend.tool.ToolExecutionRequest;
import com.example.agentbackend.tool.ToolRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "agent.model.chat.provider=stub",
        "agent.store.conversation=in-memory"
})
class AgentMetricsServiceTests {

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private ToolRegistry toolRegistry;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void recordsAgentRunMetrics() {
        var conversation = conversationService.createConversation("tenant-a", "user-1", "Metrics test", null);
        conversationService.sendMessage(conversation.id(), "Hello metrics", null);

        assertThat(meterRegistry.find("agent_run_total")
                .tag("status", "COMPLETED")
                .counter())
                .isNotNull();
        assertThat(meterRegistry.find("agent_run_latency_seconds")
                .tag("status", "COMPLETED")
                .timer())
                .isNotNull();
    }

    @Test
    void recordsToolCallMetrics() {
        toolRegistry.execute("search_order", new ToolExecutionRequest(
                UUID.randomUUID(),
                "tenant-a",
                "user-1",
                Set.of("order:read"),
                Map.of("orderId", "10086")
        ));

        assertThat(meterRegistry.find("agent_tool_call_total")
                .tag("tool", "search_order")
                .tag("risk", "READ_ONLY")
                .tag("status", "SUCCEEDED")
                .counter())
                .isNotNull();
        assertThat(meterRegistry.find("agent_tool_call_latency_seconds")
                .tag("tool", "search_order")
                .tag("risk", "READ_ONLY")
                .tag("status", "SUCCEEDED")
                .timer())
                .isNotNull();
    }
}
