package com.example.agentbackend.workflow.support;

import com.example.agentbackend.workflow.SearchOrderWorkflowNode;
import com.example.agentbackend.workflow.SupportIntakeNode;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class RefundWorkflow implements SupportWorkflow {

    private final WorkflowEngine workflowEngine;
    private final SupportIntakeNode supportIntakeNode;
    private final SearchOrderWorkflowNode searchOrderWorkflowNode;
    private final RefundResponseNode refundResponseNode;

    public RefundWorkflow(
            WorkflowEngine workflowEngine,
            SupportIntakeNode supportIntakeNode,
            SearchOrderWorkflowNode searchOrderWorkflowNode,
            RefundResponseNode refundResponseNode
    ) {
        this.workflowEngine = workflowEngine;
        this.supportIntakeNode = supportIntakeNode;
        this.searchOrderWorkflowNode = searchOrderWorkflowNode;
        this.refundResponseNode = refundResponseNode;
    }

    @Override
    public String name() {
        return "refund-workflow";
    }

    @Override
    public boolean supports(SupportIntent intent) {
        return intent.type() == SupportIntentType.REFUND_RETURN;
    }

    @Override
    public WorkflowExecutionResult execute(SupportAgentContext context, SupportIntent intent) {
        if (context.withSlots(intent.extractedSlots()).slotString("orderId").isBlank()) {
            return workflowEngine.execute(name(), context.withSlots(intent.extractedSlots()), List.of(refundResponseNode));
        }
        return workflowEngine.execute(name(), context.withSlots(intent.extractedSlots()), List.of(
                supportIntakeNode,
                searchOrderWorkflowNode,
                refundResponseNode
        ));
    }
}
