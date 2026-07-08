package com.example.agentbackend.service;

import java.time.Instant;
import java.util.UUID;

public record ConversationSummary(
        UUID id,
        String tenantId,
        String userId,
        String title,
        int messageCount,
        String lastPreview,
        Instant createdAt,
        Instant updatedAt
) {}
