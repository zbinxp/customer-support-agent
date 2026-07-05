package com.example.agentbackend.tool;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record ToolExecutionContext(
        UUID runId,
        String tenantId,
        String userId,
        Set<String> permissions,
        Instant requestedAt
) {
    public boolean hasPermission(String permission) {
        return permissions.contains(permission);
    }
}
