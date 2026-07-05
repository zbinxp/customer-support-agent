package com.example.agentbackend.workflow.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record SupportAgentContext(
        UUID runId,
        String tenantId,
        String userId,
        UUID conversationId,
        String message,
        Set<String> permissions,
        Map<String, Object> slots,
        Map<String, Object> facts,
        List<String> recentMessages
) {
    public SupportAgentContext {
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
        slots = slots == null ? Map.of() : Map.copyOf(slots);
        facts = facts == null ? Map.of() : Map.copyOf(facts);
        recentMessages = recentMessages == null ? List.of() : List.copyOf(recentMessages);
    }

    public SupportAgentContext withSlots(Map<String, Object> newSlots) {
        Map<String, Object> merged = new LinkedHashMap<>(slots);
        if (newSlots != null) {
            merged.putAll(newSlots);
        }
        return new SupportAgentContext(runId, tenantId, userId, conversationId, message, permissions, merged, facts, recentMessages);
    }

    public SupportAgentContext withFacts(Map<String, Object> newFacts) {
        Map<String, Object> merged = new LinkedHashMap<>(facts);
        if (newFacts != null) {
            merged.putAll(newFacts);
        }
        return new SupportAgentContext(runId, tenantId, userId, conversationId, message, permissions, slots, merged, recentMessages);
    }

    public String slotString(String key) {
        Object value = slots.get(key);
        return value == null ? "" : value.toString();
    }
}
