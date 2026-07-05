package com.example.agentbackend.workflow.support;

import java.util.Map;

public record SupportIntent(
        SupportIntentType type,
        double confidence,
        Map<String, Object> extractedSlots,
        String reason
) {
    public SupportIntent {
        extractedSlots = extractedSlots == null ? Map.of() : Map.copyOf(extractedSlots);
    }
}
