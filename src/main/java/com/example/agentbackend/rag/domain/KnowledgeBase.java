package com.example.agentbackend.rag.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record KnowledgeBase(
        UUID id,
        String tenantId,
        String name,
        String description,
        Map<String, Object> metadata,
        Instant createdAt,
        Instant updatedAt
) {
}
