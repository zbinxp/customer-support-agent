package com.example.agentbackend.model;

import java.time.Instant;
import java.util.UUID;

public record ModelProvider(
    UUID id,
    String name,
    String capability,
    String providerType,
    String baseUrl,
    String apiKey,
    String modelName,
    long timeoutMs,
    double temperature,
    int maxTokens,
    boolean isDefault,
    String tenantId,
    Instant createdAt,
    Instant updatedAt
) {}
