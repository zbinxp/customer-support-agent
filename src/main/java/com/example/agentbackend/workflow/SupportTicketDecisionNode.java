package com.example.agentbackend.workflow;

import com.example.agentbackend.tool.builtin.SearchOrderTool;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class SupportTicketDecisionNode implements WorkflowNode {

    @Override
    public String name() {
        return "ticket_decision";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        long startedAt = System.nanoTime();
        SearchOrderTool.Output order = (SearchOrderTool.Output) context.facts().get("order");
        if (order == null) {
            throw new IllegalStateException("order_lookup must run before ticket_decision");
        }

        boolean ticketRecommended = order.supportTicketRecommended();
        boolean canCreateTicket = context.permissions().contains("ticket:create");
        String action = ticketRecommended
                ? canCreateTicket ? "REQUEST_HUMAN_APPROVAL" : "ASK_AGENT_TO_CREATE_TICKET"
                : "NO_TICKET";
        Map<String, Object> ticketDraft = ticketRecommended
                ? Map.of(
                        "orderId", order.orderId(),
                        "title", "Delivery exception for order " + order.orderId(),
                        "description", order.summary()
                )
                : Map.of();

        Map<String, Object> output = Map.of(
                "ticketRecommended", ticketRecommended,
                "canCreateTicket", canCreateTicket,
                "action", action,
                "ticketDraft", ticketDraft
        );
        return new WorkflowNodeResult(
                name(),
                "SUCCEEDED",
                Map.of("orderStatus", order.status(), "supportTicketRecommended", ticketRecommended),
                output,
                Map.of("ticketDecision", output),
                elapsed(startedAt)
        );
    }

    private long elapsed(long startedAt) {
        return Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
    }
}
