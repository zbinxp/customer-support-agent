package com.example.agentbackend.workflow.support;

import com.example.agentbackend.workflow.SearchOrderWorkflowNode;
import com.example.agentbackend.workflow.SupportFinalResponseNode;
import com.example.agentbackend.workflow.SupportIntakeNode;
import com.example.agentbackend.workflow.SupportTicketDecisionNode;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class LogisticsIssueWorkflow implements SupportWorkflow {

    private final WorkflowEngine workflowEngine;
    private final SupportIntakeNode supportIntakeNode;
    private final SearchOrderWorkflowNode searchOrderWorkflowNode;
    private final SupportTicketDecisionNode supportTicketDecisionNode;
    private final SupportFinalResponseNode supportFinalResponseNode;

    public LogisticsIssueWorkflow(
            WorkflowEngine workflowEngine,
            SupportIntakeNode supportIntakeNode,
            SearchOrderWorkflowNode searchOrderWorkflowNode,
            SupportTicketDecisionNode supportTicketDecisionNode,
            SupportFinalResponseNode supportFinalResponseNode
    ) {
        this.workflowEngine = workflowEngine;
        this.supportIntakeNode = supportIntakeNode;
        this.searchOrderWorkflowNode = searchOrderWorkflowNode;
        this.supportTicketDecisionNode = supportTicketDecisionNode;
        this.supportFinalResponseNode = supportFinalResponseNode;
    }

    @Override
    public String name() {
        return "customer-support-v1";
    }

    @Override
    public boolean supports(SupportIntent intent) {
        return intent.type() == SupportIntentType.LOGISTICS_ISSUE;
    }

    @Override
    public WorkflowExecutionResult execute(SupportAgentContext context, SupportIntent intent) {
        return workflowEngine.execute(name(), context.withSlots(intent.extractedSlots()), List.of(
                supportIntakeNode,
                searchOrderWorkflowNode,
                supportTicketDecisionNode,
                supportFinalResponseNode
        ));
    }
}
