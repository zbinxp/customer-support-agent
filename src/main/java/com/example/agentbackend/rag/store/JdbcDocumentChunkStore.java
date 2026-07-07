package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.ChunkEmbeddingStatus;
import com.example.agentbackend.rag.domain.DocumentChunk;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@ConditionalOnProperty(name = "agent.store.rag", havingValue = "jdbc")
public class JdbcDocumentChunkStore implements DocumentChunkStore {

    private final JdbcTemplate jdbcTemplate;
    private final RagStoreMapper mapper;

    public JdbcDocumentChunkStore(JdbcTemplate jdbcTemplate, RagStoreMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public DocumentChunk save(DocumentChunk chunk) {
        jdbcTemplate.update("""
                        INSERT INTO document_chunk (
                            id, knowledge_base_id, document_id, tenant_id, chunk_index, section_title,
                            content, token_count, embedding_model, embedding_status, embedding_latency_ms,
                            metadata_json, embedding, hierarchy_level, parent_chunk_id, section_context,
                            created_at
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::vector, ?, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            knowledge_base_id = EXCLUDED.knowledge_base_id,
                            document_id = EXCLUDED.document_id,
                            tenant_id = EXCLUDED.tenant_id,
                            chunk_index = EXCLUDED.chunk_index,
                            section_title = EXCLUDED.section_title,
                            content = EXCLUDED.content,
                            token_count = EXCLUDED.token_count,
                            embedding_model = EXCLUDED.embedding_model,
                            embedding_status = EXCLUDED.embedding_status,
                            embedding_latency_ms = EXCLUDED.embedding_latency_ms,
                            metadata_json = EXCLUDED.metadata_json,
                            embedding = EXCLUDED.embedding,
                            hierarchy_level = EXCLUDED.hierarchy_level,
                            parent_chunk_id = EXCLUDED.parent_chunk_id,
                            section_context = EXCLUDED.section_context
                        """,
                chunk.id(),
                chunk.knowledgeBaseId(),
                chunk.documentId(),
                chunk.tenantId(),
                chunk.chunkIndex(),
                chunk.sectionTitle(),
                chunk.content(),
                chunk.tokenCount(),
                chunk.embeddingModel(),
                chunk.embeddingStatus().name(),
                chunk.embeddingLatencyMs(),
                mapper.toJson(chunk.metadata()),
                mapper.toVectorLiteral(chunk.embedding()),
                chunk.hierarchyLevel(),
                chunk.parentChunkId(),
                chunk.sectionContext(),
                timestamp(chunk.createdAt())
        );
        return chunk;
    }

    @Override
    @Transactional
    public List<DocumentChunk> saveAll(List<DocumentChunk> documentChunks) {
        documentChunks.forEach(this::save);
        return List.copyOf(documentChunks);
    }

    @Override
    public Optional<DocumentChunk> findById(UUID id) {
        List<DocumentChunk> rows = jdbcTemplate.query("""
                        SELECT id, knowledge_base_id, document_id, tenant_id, chunk_index, section_title,
                               content, token_count, embedding_model, embedding_status, embedding_latency_ms,
                               metadata_json::text AS metadata_json, embedding::text AS embedding,
                               hierarchy_level, parent_chunk_id, section_context, created_at
                        FROM document_chunk
                        WHERE id = ?
                        """,
                (rs, rowNum) -> row(rs),
                id
        );
        return rows.stream().findFirst();
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM document_chunk WHERE id = ?", id);
    }

    @Override
    public void deleteAllById(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        String placeholders = ids.stream().map(id -> "?").collect(java.util.stream.Collectors.joining(","));
        jdbcTemplate.update("DELETE FROM document_chunk WHERE id IN (" + placeholders + ")", ids.toArray());
    }

    @Override
    public List<DocumentChunk> findByDocumentId(UUID documentId) {
        return jdbcTemplate.query("""
                        SELECT id, knowledge_base_id, document_id, tenant_id, chunk_index, section_title,
                               content, token_count, embedding_model, embedding_status, embedding_latency_ms,
                               metadata_json::text AS metadata_json, embedding::text AS embedding,
                               hierarchy_level, parent_chunk_id, section_context, created_at
                        FROM document_chunk
                        WHERE document_id = ?
                        ORDER BY chunk_index
                        """,
                (rs, rowNum) -> row(rs),
                documentId
        );
    }

    @Override
    public List<DocumentChunk> findByTenantIdAndKnowledgeBaseId(String tenantId, UUID knowledgeBaseId) {
        return jdbcTemplate.query("""
                        SELECT id, knowledge_base_id, document_id, tenant_id, chunk_index, section_title,
                               content, token_count, embedding_model, embedding_status, embedding_latency_ms,
                               metadata_json::text AS metadata_json, embedding::text AS embedding,
                               hierarchy_level, parent_chunk_id, section_context, created_at
                        FROM document_chunk
                        WHERE tenant_id = ? AND knowledge_base_id = ?
                        ORDER BY document_id, chunk_index
                        """,
                (rs, rowNum) -> row(rs),
                tenantId,
                knowledgeBaseId
        );
    }

    @Override
    public List<DocumentChunkCandidate> findNearestEmbedded(
            String tenantId,
            UUID knowledgeBaseId,
            List<Double> queryVector,
            int limit
    ) {
        if (queryVector == null || queryVector.isEmpty() || limit <= 0) {
            return List.of();
        }
        String vectorLiteral = mapper.toVectorLiteral(queryVector);
        return jdbcTemplate.query("""
                        SELECT id, knowledge_base_id, document_id, tenant_id, chunk_index, section_title,
                               content, token_count, embedding_model, embedding_status, embedding_latency_ms,
                               metadata_json::text AS metadata_json, embedding::text AS embedding,
                               hierarchy_level, parent_chunk_id, section_context, created_at,
                               1 - (embedding <=> ?::vector) AS retrieval_score
                        FROM document_chunk
                        WHERE tenant_id = ?
                          AND knowledge_base_id = ?
                          AND embedding_status = 'EMBEDDED'
                          AND embedding IS NOT NULL
                          AND vector_dims(embedding) = ?
                        ORDER BY embedding <=> ?::vector, document_id, chunk_index
                        LIMIT ?
                        """,
                (rs, rowNum) -> new DocumentChunkCandidate(row(rs), rs.getDouble("retrieval_score")),
                vectorLiteral,
                tenantId,
                knowledgeBaseId,
                queryVector.size(),
                vectorLiteral,
                limit
        );
    }

    private DocumentChunk row(ResultSet rs) throws java.sql.SQLException {
        return new DocumentChunk(
                uuid(rs, "id"),
                uuid(rs, "knowledge_base_id"),
                uuid(rs, "document_id"),
                rs.getString("tenant_id"),
                rs.getInt("chunk_index"),
                rs.getString("section_title"),
                rs.getString("content"),
                rs.getInt("token_count"),
                rs.getString("embedding_model"),
                ChunkEmbeddingStatus.valueOf(rs.getString("embedding_status")),
                mapper.vectorFromText(rs.getString("embedding")),
                rs.getLong("embedding_latency_ms"),
                mapper.mapFromJson(rs.getString("metadata_json")),
                rs.getString("hierarchy_level"),
                uuid(rs, "parent_chunk_id"),
                rs.getString("section_context"),
                instant(rs, "created_at")
        );
    }

    private Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private Instant instant(ResultSet rs, String column) throws java.sql.SQLException {
        Timestamp timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }

    private UUID uuid(ResultSet rs, String column) throws java.sql.SQLException {
        Object value = rs.getObject(column);
        return value == null ? null : (UUID) value;
    }
}
