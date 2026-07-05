package com.example.agentbackend.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditLog(
        UUID id,
        UUID runId,
        String userId,
        String action,
        String resourceType,
        String resourceId,
        String status,
        Map<String, Object> details,
        Instant createdAt
) {
}
