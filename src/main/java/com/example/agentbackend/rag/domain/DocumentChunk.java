package com.example.agentbackend.rag.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record DocumentChunk(
        UUID id,
        UUID knowledgeBaseId,
        UUID documentId,
        String tenantId,
        int chunkIndex,
        String sectionTitle,
        String content,
        int tokenCount,
        String embeddingModel,
        ChunkEmbeddingStatus embeddingStatus,
        List<Double> embedding,
        long embeddingLatencyMs,
        Map<String, Object> metadata,
        String hierarchyLevel,
        UUID parentChunkId,
        String sectionContext,
        Instant createdAt
) {
}
