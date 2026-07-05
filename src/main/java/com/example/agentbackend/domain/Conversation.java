package com.example.agentbackend.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record Conversation(
        UUID id,
        String tenantId,
        String userId,
        String title,
        List<Message> messages,
        Instant createdAt,
        Instant updatedAt
) {
}
