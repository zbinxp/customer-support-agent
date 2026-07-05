package com.example.agentbackend.workflow;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class SupportIntakeNode implements WorkflowNode {

    @Override
    public String name() {
        return "support_intake";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        long startedAt = System.nanoTime();
        String question = context.inputString("question").trim();
        String orderId = context.inputString("orderId").trim();
        if (question.isBlank()) {
            throw new IllegalArgumentException("question must not be blank");
        }
        if (orderId.isBlank()) {
            throw new IllegalArgumentException("orderId must not be blank");
        }

        Map<String, Object> output = Map.of(
                "question", question,
                "orderId", orderId,
                "intent", "ORDER_SUPPORT"
        );
        return new WorkflowNodeResult(
                name(),
                "SUCCEEDED",
                Map.of("question", question, "orderId", orderId),
                output,
                output,
                elapsed(startedAt)
        );
    }

    private long elapsed(long startedAt) {
        return Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
    }
}
