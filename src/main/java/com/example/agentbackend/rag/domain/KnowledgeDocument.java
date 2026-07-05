package com.example.agentbackend.rag.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record KnowledgeDocument(
        UUID id,
        UUID knowledgeBaseId,
        String tenantId,
        String title,
        DocumentSourceType sourceType,
        String sourceUri,
        DocumentStatus status,
        Map<String, Object> metadata,
        Instant createdAt,
        Instant updatedAt
) {
}
