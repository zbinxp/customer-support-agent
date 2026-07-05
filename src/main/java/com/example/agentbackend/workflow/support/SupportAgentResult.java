package com.example.agentbackend.workflow.support;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.workflow.WorkflowNodeResult;

import java.util.List;

public record SupportAgentResult(
        AgentRun agentRun,
        List<SupportIntent> intents,
        String workflow,
        List<WorkflowNodeResult> nodes,
        List<ChildWorkflowExecution> childExecutions
) {
    public SupportAgentResult {
        intents = intents == null ? List.of() : List.copyOf(intents);
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        childExecutions = childExecutions == null ? List.of() : List.copyOf(childExecutions);
    }
}
