package com.example.agentbackend.rag.service;

import java.util.UUID;

public record EmbeddingJobResult(
        UUID documentId,
        int embeddedChunks,
        String embeddingModel,
        long totalLatencyMs
) {
}
