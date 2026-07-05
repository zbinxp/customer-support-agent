package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.DocumentChunk;

import java.util.List;
import java.util.UUID;

public interface DocumentChunkStore {

    DocumentChunk save(DocumentChunk chunk);

    List<DocumentChunk> saveAll(List<DocumentChunk> documentChunks);

    List<DocumentChunk> findByDocumentId(UUID documentId);

    void deleteAllById(List<UUID> ids);

    List<DocumentChunk> findByTenantIdAndKnowledgeBaseId(String tenantId, UUID knowledgeBaseId);

    List<DocumentChunkCandidate> findNearestEmbedded(
            String tenantId,
            UUID knowledgeBaseId,
            List<Double> queryVector,
            int limit
    );
}
