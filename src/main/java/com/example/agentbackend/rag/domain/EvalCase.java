package com.example.agentbackend.rag.domain;

import java.time.Instant;
import java.util.UUID;

public record EvalCase(
    UUID id,
    UUID datasetId,
    String question,
    UUID expectedDocumentId,
    Integer expectedChunkIndex,
    String goldenAnswer,
    Instant createdAt,
    Instant updatedAt
) {}
