package com.example.agentbackend.tool;

import com.example.agentbackend.tool.builtin.OrderLookupClient;
import com.example.agentbackend.tool.builtin.SearchOrderTool;
import com.example.agentbackend.tool.builtin.SearchOrderToolProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SearchOrderToolTests {

    private final ExecutorService executorService = Executors.newSingleThreadExecutor();

    @AfterEach
    void shutdownExecutor() {
        executorService.shutdownNow();
    }

    @Test
    void returnsOrderWhenLookupCompletesBeforeTimeout() {
        SearchOrderTool tool = new SearchOrderTool(
                orderId -> new SearchOrderTool.Output(orderId, "DELIVERED", "Delivered", false),
                properties(100),
                executorService
        );

        SearchOrderTool.Output output = tool.execute(
                new SearchOrderTool.Input("10010"),
                context()
        );

        assertThat(output.orderId()).isEqualTo("10010");
        assertThat(output.status()).isEqualTo("DELIVERED");
    }

    @Test
    void throwsToolTimeoutWhenLookupExceedsTimeout() {
        SearchOrderTool tool = new SearchOrderTool(
                slowLookupClient(),
                properties(20),
                executorService
        );

        assertThatThrownBy(() -> tool.execute(new SearchOrderTool.Input("10086"), context()))
                .isInstanceOf(ToolTimeoutException.class)
                .hasMessageContaining("search_order")
                .hasMessageContaining("20ms");
    }

    private SearchOrderToolProperties properties(long timeoutMs) {
        SearchOrderToolProperties properties = new SearchOrderToolProperties();
        properties.setTimeoutMs(timeoutMs);
        return properties;
    }

    private OrderLookupClient slowLookupClient() {
        return orderId -> {
            try {
                Thread.sleep(1_000);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            return new SearchOrderTool.Output(orderId, "DELIVERED", "Delivered", false);
        };
    }

    private ToolExecutionContext context() {
        return new ToolExecutionContext(
                UUID.randomUUID(),
                "tenant-a",
                "user-1",
                Set.of("order:read"),
                Instant.now()
        );
    }
}
