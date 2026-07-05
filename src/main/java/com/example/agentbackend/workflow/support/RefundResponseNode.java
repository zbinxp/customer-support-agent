package com.example.agentbackend.workflow.support;

import com.example.agentbackend.tool.builtin.SearchOrderTool;
import com.example.agentbackend.workflow.WorkflowContext;
import com.example.agentbackend.workflow.WorkflowNode;
import com.example.agentbackend.workflow.WorkflowNodeResult;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class RefundResponseNode implements WorkflowNode {
    @Override
    public String name() {
        return "refund_action_decision";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        long startedAt = System.nanoTime();
        SearchOrderTool.Output order = (SearchOrderTool.Output) context.facts().get("order");
        String orderSummary = order == null ? "未提供订单信息" : "订单 " + order.orderId() + " 当前状态为 " + order.status();
        String answer = orderSummary + "。退款/退货申请属于写操作，当前先给出咨询结论；真正创建退款申请需要后续审批。";
        return new WorkflowNodeResult(
                name(),
                "SUCCEEDED",
                Map.of(),
                Map.of("answer", answer),
                Map.of("finalAnswer", answer, "refundWriteRequiresApproval", true),
                Math.max(1, (System.nanoTime() - startedAt) / 1_000_000)
        );
    }
}
