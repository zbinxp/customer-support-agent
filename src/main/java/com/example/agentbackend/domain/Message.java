package com.example.agentbackend.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record Message(
        UUID id,
        UUID conversationId,
        MessageRole role,
        String content,
        Map<String, Object> metadata,
        Instant createdAt
) {
}
