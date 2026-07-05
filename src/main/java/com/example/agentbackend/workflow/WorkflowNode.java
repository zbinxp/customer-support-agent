package com.example.agentbackend.workflow;

public interface WorkflowNode {

    String name();

    WorkflowNodeResult execute(WorkflowContext context);
}
