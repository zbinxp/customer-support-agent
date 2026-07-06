package com.example.agentbackend.rag.domain;

import java.time.Instant;
import java.util.UUID;

public record EvalDataset(
    UUID id,
    String name,
    String description,
    String tenantId,
    Instant createdAt,
    Instant updatedAt
) {}
