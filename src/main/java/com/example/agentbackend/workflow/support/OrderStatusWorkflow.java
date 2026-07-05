package com.example.agentbackend.workflow.support;

import com.example.agentbackend.workflow.SearchOrderWorkflowNode;
import com.example.agentbackend.workflow.SupportIntakeNode;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrderStatusWorkflow implements SupportWorkflow {

    private final WorkflowEngine workflowEngine;
    private final SupportIntakeNode supportIntakeNode;
    private final SearchOrderWorkflowNode searchOrderWorkflowNode;
    private final OrderStatusResponseNode orderStatusResponseNode;

    public OrderStatusWorkflow(
            WorkflowEngine workflowEngine,
            SupportIntakeNode supportIntakeNode,
            SearchOrderWorkflowNode searchOrderWorkflowNode,
            OrderStatusResponseNode orderStatusResponseNode
    ) {
        this.workflowEngine = workflowEngine;
        this.supportIntakeNode = supportIntakeNode;
        this.searchOrderWorkflowNode = searchOrderWorkflowNode;
        this.orderStatusResponseNode = orderStatusResponseNode;
    }

    @Override
    public String name() {
        return "order-status-workflow";
    }

    @Override
    public boolean supports(SupportIntent intent) {
        return intent.type() == SupportIntentType.ORDER_STATUS;
    }

    @Override
    public WorkflowExecutionResult execute(SupportAgentContext context, SupportIntent intent) {
        return workflowEngine.execute(name(), context.withSlots(intent.extractedSlots()), List.of(
                supportIntakeNode,
                searchOrderWorkflowNode,
                orderStatusResponseNode
        ));
    }
}
