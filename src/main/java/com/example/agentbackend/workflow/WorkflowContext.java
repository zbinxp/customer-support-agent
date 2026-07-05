package com.example.agentbackend.workflow;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record WorkflowContext(
        UUID runId,
        String tenantId,
        String userId,
        Set<String> permissions,
        Map<String, Object> input,
        Map<String, Object> facts
) {
    public WorkflowContext withFacts(Map<String, Object> newFacts) {
        Map<String, Object> mergedFacts = new LinkedHashMap<>(facts);
        mergedFacts.putAll(newFacts);
        return new WorkflowContext(runId, tenantId, userId, permissions, input, Map.copyOf(mergedFacts));
    }

    public String inputString(String key) {
        Object value = input.get(key);
        return value == null ? "" : value.toString();
    }
}
