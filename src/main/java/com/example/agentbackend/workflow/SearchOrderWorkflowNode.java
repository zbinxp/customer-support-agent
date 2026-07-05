package com.example.agentbackend.workflow;

import com.example.agentbackend.tool.ToolExecutionRequest;
import com.example.agentbackend.tool.ToolRegistry;
import com.example.agentbackend.tool.builtin.SearchOrderTool;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class SearchOrderWorkflowNode implements WorkflowNode {

    private final ToolRegistry toolRegistry;

    public SearchOrderWorkflowNode(ToolRegistry toolRegistry) {
        this.toolRegistry = toolRegistry;
    }

    @Override
    public String name() {
        return "order_lookup";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        long startedAt = System.nanoTime();
        String orderId = context.inputString("orderId").trim();
        var toolResult = toolRegistry.execute(
                "search_order",
                new ToolExecutionRequest(
                        context.runId(),
                        context.tenantId(),
                        context.userId(),
                        context.permissions(),
                        Map.of("orderId", orderId)
                )
        );
        SearchOrderTool.Output order = (SearchOrderTool.Output) toolResult.output();
        Map<String, Object> output = Map.of(
                "toolName", toolResult.toolName(),
                "order", order,
                "durationMs", toolResult.durationMs()
        );
        return new WorkflowNodeResult(
                name(),
                "SUCCEEDED",
                Map.of("orderId", orderId),
                output,
                Map.of("order", order),
                elapsed(startedAt)
        );
    }

    private long elapsed(long startedAt) {
        return Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
    }
}
