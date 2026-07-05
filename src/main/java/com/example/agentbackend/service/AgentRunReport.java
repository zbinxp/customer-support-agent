package com.example.agentbackend.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AgentRunReport(
        UUID runId,
        String status,
        String workflow,
        long durationMs,
        TokenUsageSummary tokenUsage,
        List<StepSummary> steps,
        List<ToolSummary> tools,
        FailureSummary failure
) {
    public record TokenUsageSummary(
            String provider,
            String model,
            int inputTokens,
            int outputTokens,
            int totalTokens,
            long latencyMs
    ) {
    }

    public record StepSummary(
            String name,
            String status,
            long latencyMs,
            Map<String, Object> input,
            Map<String, Object> output
    ) {
    }

    public record ToolSummary(
            String toolName,
            String status,
            String riskLevel,
            long durationMs,
            String errorMessage
    ) {
    }

    public record FailureSummary(
            String type,
            String message,
            boolean recoverable
    ) {
    }
}
