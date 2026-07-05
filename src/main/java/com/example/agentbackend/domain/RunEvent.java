package com.example.agentbackend.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RunEvent(
        UUID id,
        UUID runId,
        RunEventType type,
        String message,
        Map<String, Object> payload,
        Instant createdAt
) {
}
