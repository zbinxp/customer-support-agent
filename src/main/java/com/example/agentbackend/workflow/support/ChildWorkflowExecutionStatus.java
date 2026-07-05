package com.example.agentbackend.workflow.support;

public enum ChildWorkflowExecutionStatus {
    RUNNING,
    COMPLETED,
    NEED_HUMAN_APPROVAL,
    FAILED
}
