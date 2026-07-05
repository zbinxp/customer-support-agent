package com.example.agentbackend.workflow.support;

import java.util.List;
import java.util.UUID;

public interface ChildWorkflowExecutionStore {
    ChildWorkflowExecution save(ChildWorkflowExecution execution);

    List<ChildWorkflowExecution> findByParentRunId(UUID parentRunId);
}
