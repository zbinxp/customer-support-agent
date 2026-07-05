package com.example.agentbackend.rag.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record DocumentIngestion(
        UUID id,
        String tenantId,
        UUID knowledgeBaseId,
        UUID documentId,
        String originalFileName,
        String contentType,
        long fileSize,
        String sha256,
        String storagePath,
        DocumentSourceType sourceType,
        DocumentIngestionStatus status,
        DocumentIngestionStage currentStage,
        String errorMessage,
        DocumentIngestionStage errorStage,
        int chunkCount,
        int embeddedChunkCount,
        Map<String, Object> metadata,
        Instant createdAt,
        Instant updatedAt,
        Instant completedAt
) {
}
