package com.example.agentbackend.workflow.support;

import com.example.agentbackend.tool.builtin.SearchOrderTool;
import com.example.agentbackend.workflow.WorkflowContext;
import com.example.agentbackend.workflow.WorkflowNode;
import com.example.agentbackend.workflow.WorkflowNodeResult;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class OrderStatusResponseNode implements WorkflowNode {
    @Override
    public String name() {
        return "order_status_response";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        long startedAt = System.nanoTime();
        SearchOrderTool.Output order = (SearchOrderTool.Output) context.facts().get("order");
        if (order == null) {
            throw new IllegalStateException("order_lookup must run before order_status_response");
        }
        String answer = "订单 " + order.orderId() + " 当前状态为 " + order.status()
                + "，说明：" + order.summary() + "。";
        return new WorkflowNodeResult(
                name(),
                "SUCCEEDED",
                Map.of("orderId", order.orderId()),
                Map.of("answer", answer),
                Map.of("finalAnswer", answer),
                Math.max(1, (System.nanoTime() - startedAt) / 1_000_000)
        );
    }
}
