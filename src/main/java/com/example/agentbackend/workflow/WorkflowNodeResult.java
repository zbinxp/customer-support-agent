package com.example.agentbackend.workflow;

import java.util.Map;

public record WorkflowNodeResult(
        String nodeName,
        String status,
        Map<String, Object> input,
        Map<String, Object> output,
        Map<String, Object> facts,
        long latencyMs
) {
}
