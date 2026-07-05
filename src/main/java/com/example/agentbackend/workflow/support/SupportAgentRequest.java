package com.example.agentbackend.workflow.support;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record SupportAgentRequest(
        String tenantId,
        String userId,
        UUID conversationId,
        String message,
        Map<String, Object> slots,
        Set<String> permissions
) {
    public SupportAgentRequest {
        slots = slots == null ? Map.of() : Map.copyOf(slots);
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
    }
}
