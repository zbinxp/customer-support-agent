package com.example.agentbackend.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ToolCall(
        UUID id,
        UUID runId,
        String toolName,
        ToolRiskLevel riskLevel,
        ToolCallStatus status,
        Map<String, Object> input,
        Map<String, Object> output,
        String errorMessage,
        Instant requestedAt,
        Instant approvedAt,
        Instant completedAt
) {
}
