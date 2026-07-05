package com.example.agentbackend.workflow.support;

import com.example.agentbackend.workflow.WorkflowNodeResult;

import java.util.List;
import java.util.Map;

public record WorkflowExecutionResult(
        String workflowName,
        SupportAgentContext context,
        List<WorkflowNodeResult> nodes,
        String finalAnswer,
        Map<String, Object> trace
) {
    public WorkflowExecutionResult {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        trace = trace == null ? Map.of() : Map.copyOf(trace);
    }
}
