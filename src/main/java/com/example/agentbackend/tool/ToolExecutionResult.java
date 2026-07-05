package com.example.agentbackend.tool;

import com.example.agentbackend.domain.ToolRiskLevel;

public record ToolExecutionResult(
        String toolName,
        ToolRiskLevel riskLevel,
        Object output,
        long durationMs
) {
}
