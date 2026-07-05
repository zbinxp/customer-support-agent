package com.example.agentbackend.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AgentRun(
        UUID id,
        UUID conversationId,
        String userId,
        AgentRunStatus status,
        String userInput,
        String finalAnswer,
        List<ToolCall> toolCalls,
        List<RunEvent> events,
        ModelUsage usage,
        Map<String, Object> context,
        Instant createdAt,
        Instant updatedAt,
        Instant completedAt
) {
}
