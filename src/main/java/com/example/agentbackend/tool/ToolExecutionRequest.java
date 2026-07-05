package com.example.agentbackend.tool;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record ToolExecutionRequest(
        UUID runId,
        String tenantId,
        String userId,
        Set<String> permissions,
        Map<String, Object> input
) {
}
