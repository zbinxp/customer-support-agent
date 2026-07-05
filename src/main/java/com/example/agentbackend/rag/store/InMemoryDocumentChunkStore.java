package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.DocumentChunk;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
@ConditionalOnProperty(name = "agent.store.rag", havingValue = "memory", matchIfMissing = true)
public class InMemoryDocumentChunkStore implements DocumentChunkStore {

    private final ConcurrentMap<UUID, DocumentChunk> chunks = new ConcurrentHashMap<>();

    @Override
    public DocumentChunk save(DocumentChunk chunk) {
        chunks.put(chunk.id(), chunk);
        return chunk;
    }

    @Override
    public List<DocumentChunk> saveAll(List<DocumentChunk> documentChunks) {
        documentChunks.forEach(this::save);
        return List.copyOf(documentChunks);
    }

    @Override
    public List<DocumentChunk> findByDocumentId(UUID documentId) {
        return chunks.values().stream()
                .filter(chunk -> documentId.equals(chunk.documentId()))
                .sorted(Comparator.comparing(DocumentChunk::chunkIndex))
                .toList();
    }

    @Override
    public List<DocumentChunk> findByTenantIdAndKnowledgeBaseId(String tenantId, UUID knowledgeBaseId) {
        return chunks.values().stream()
                .filter(chunk -> tenantId.equals(chunk.tenantId()))
                .filter(chunk -> knowledgeBaseId.equals(chunk.knowledgeBaseId()))
                .sorted(Comparator.comparing(DocumentChunk::documentId).thenComparing(DocumentChunk::chunkIndex))
                .toList();
    }

    @Override
    public List<DocumentChunkCandidate> findNearestEmbedded(
            String tenantId,
            UUID knowledgeBaseId,
            List<Double> queryVector,
            int limit
    ) {
        return findByTenantIdAndKnowledgeBaseId(tenantId, knowledgeBaseId).stream()
                .filter(chunk -> chunk.embeddingStatus() == com.example.agentbackend.rag.domain.ChunkEmbeddingStatus.EMBEDDED)
                .filter(chunk -> chunk.embedding() != null && chunk.embedding().size() == queryVector.size())
                .map(chunk -> new DocumentChunkCandidate(chunk, cosineSimilarity(queryVector, chunk.embedding())))
                .sorted(Comparator.comparingDouble(DocumentChunkCandidate::retrievalScore).reversed())
                .limit(Math.max(0, limit))
                .toList();
    }

    private double cosineSimilarity(List<Double> left, List<Double> right) {
        double dot = 0;
        double leftMagnitude = 0;
        double rightMagnitude = 0;
        for (int i = 0; i < left.size(); i++) {
            double leftValue = left.get(i);
            double rightValue = right.get(i);
            dot += leftValue * rightValue;
            leftMagnitude += leftValue * leftValue;
            rightMagnitude += rightValue * rightValue;
        }
        if (leftMagnitude == 0 || rightMagnitude == 0) {
            return 0;
        }
        return dot / (Math.sqrt(leftMagnitude) * Math.sqrt(rightMagnitude));
    }
}
