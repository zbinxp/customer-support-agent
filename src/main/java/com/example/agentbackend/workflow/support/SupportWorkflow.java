package com.example.agentbackend.workflow.support;

public interface SupportWorkflow {
    String name();

    boolean supports(SupportIntent intent);

    WorkflowExecutionResult execute(SupportAgentContext context, SupportIntent intent);
}
