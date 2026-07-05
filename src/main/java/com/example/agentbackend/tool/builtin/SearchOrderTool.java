package com.example.agentbackend.tool.builtin;

import com.example.agentbackend.domain.ToolRiskLevel;
import com.example.agentbackend.tool.AgentTool;
import com.example.agentbackend.tool.ToolExecutionException;
import com.example.agentbackend.tool.ToolExecutionContext;
import com.example.agentbackend.tool.ToolTimeoutException;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;

@Component
public class SearchOrderTool implements AgentTool<SearchOrderTool.Input, SearchOrderTool.Output> {

    private final OrderLookupClient orderLookupClient;
    private final SearchOrderToolProperties properties;
    private final ExecutorService executorService;

    public SearchOrderTool(
            OrderLookupClient orderLookupClient,
            SearchOrderToolProperties properties,
            @Qualifier("searchOrderToolExecutor") ExecutorService executorService
    ) {
        this.orderLookupClient = orderLookupClient;
        this.properties = properties;
        this.executorService = executorService;
    }

    @Override
    public String name() {
        return "search_order";
    }

    @Override
    public String description() {
        return "Search an order by order id and return logistics status.";
    }

    @Override
    public Class<Input> inputType() {
        return Input.class;
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.READ_ONLY;
    }

    @Override
    public Set<String> requiredPermissions() {
        return Set.of("order:read");
    }

    @Override
    public Output execute(Input input, ToolExecutionContext context) {
        long timeoutMs = properties.getTimeoutMs();
        Future<Output> future = executorService.submit(() -> orderLookupClient.findByOrderId(input.orderId()));
        try {
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            future.cancel(true);
            throw new ToolTimeoutException(name(), timeoutMs);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ToolTimeoutException(name(), timeoutMs);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new ToolExecutionException("Order lookup failed: " + cause.getMessage());
        }
    }

    public record Input(@NotBlank String orderId) {
    }

    public record Output(
            String orderId,
            String status,
            String summary,
            boolean supportTicketRecommended
    ) {
    }
}
