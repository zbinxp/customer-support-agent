package com.example.agentbackend.rag.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record EvalRun(
    UUID id,
    UUID datasetId,
    String tenantId,
    String name,
    List<UUID> knowledgeBaseIds,
    EvalRunStatus status,
    Map<String, Object> config,
    Map<String, Object> metrics,
    int totalCases,
    int passedCases,
    int failedCases,
    long durationMs,
    Instant createdAt,
    Instant completedAt
) {}
