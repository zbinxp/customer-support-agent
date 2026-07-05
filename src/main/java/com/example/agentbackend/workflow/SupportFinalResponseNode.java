package com.example.agentbackend.workflow;

import com.example.agentbackend.tool.builtin.SearchOrderTool;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class SupportFinalResponseNode implements WorkflowNode {

    @Override
    public String name() {
        return "final_response";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        long startedAt = System.nanoTime();
        SearchOrderTool.Output order = (SearchOrderTool.Output) context.facts().get("order");
        @SuppressWarnings("unchecked")
        Map<String, Object> ticketDecision = (Map<String, Object>) context.facts().get("ticketDecision");
        if (order == null || ticketDecision == null) {
            throw new IllegalStateException("order_lookup and ticket_decision must run before final_response");
        }

        String action = ticketDecision.get("action").toString();
        String answer = switch (action) {
            case "REQUEST_HUMAN_APPROVAL" -> "订单 " + order.orderId() + " 当前状态为 " + order.status()
                    + "，原因：" + order.summary() + "。建议创建客服工单，下一步需要人工审批后执行写操作。";
            case "ASK_AGENT_TO_CREATE_TICKET" -> "订单 " + order.orderId() + " 当前状态为 " + order.status()
                    + "，原因：" + order.summary() + "。建议创建客服工单，但当前用户缺少 ticket:create 权限。";
            default -> "订单 " + order.orderId() + " 当前状态为 " + order.status()
                    + "，说明：" + order.summary() + "。当前不需要创建客服工单。";
        };

        return new WorkflowNodeResult(
                name(),
                "SUCCEEDED",
                Map.of("action", action),
                Map.of("answer", answer),
                Map.of("finalAnswer", answer),
                elapsed(startedAt)
        );
    }

    private long elapsed(long startedAt) {
        return Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
    }
}
