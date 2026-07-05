package com.example.agentbackend.workflow;

import com.example.agentbackend.domain.AgentRun;

import java.util.List;

public record SupportAgentWorkflowResult(
        AgentRun agentRun,
        List<WorkflowNodeResult> nodes
) {
}
