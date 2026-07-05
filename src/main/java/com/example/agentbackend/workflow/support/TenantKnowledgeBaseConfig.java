package com.example.agentbackend.workflow.support;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record TenantKnowledgeBaseConfig(
        UUID id,
        String tenantId,
        String purpose,
        UUID knowledgeBaseId,
        boolean enabled,
        Map<String, Object> metadata,
        Instant createdAt,
        Instant updatedAt
) {
    public TenantKnowledgeBaseConfig {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}
