package com.example.agentbackend.workflow.intent;

import java.util.List;
import java.util.Map;
import java.util.Set;

public record SupportIntentPromptRequest(
        String tenantId,
        String userId,
        String message,
        Map<String, Object> slots,
        Set<String> permissions,
        List<String> recentMessages
) {
}
