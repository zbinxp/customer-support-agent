package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.domain.DocumentStatus;
import com.example.agentbackend.rag.domain.KnowledgeDocument;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@ConditionalOnProperty(name = "agent.store.rag", havingValue = "jdbc")
public class JdbcKnowledgeDocumentStore implements KnowledgeDocumentStore {

    private final JdbcTemplate jdbcTemplate;
    private final RagStoreMapper mapper;

    public JdbcKnowledgeDocumentStore(JdbcTemplate jdbcTemplate, RagStoreMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public KnowledgeDocument save(KnowledgeDocument document) {
        jdbcTemplate.update("""
                        INSERT INTO knowledge_document (
                            id, knowledge_base_id, tenant_id, title, source_type, source_uri,
                            status, metadata_json, created_at, updated_at
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            knowledge_base_id = EXCLUDED.knowledge_base_id,
                            tenant_id = EXCLUDED.tenant_id,
                            title = EXCLUDED.title,
                            source_type = EXCLUDED.source_type,
                            source_uri = EXCLUDED.source_uri,
                            status = EXCLUDED.status,
                            metadata_json = EXCLUDED.metadata_json,
                            updated_at = EXCLUDED.updated_at
                        """,
                document.id(),
                document.knowledgeBaseId(),
                document.tenantId(),
                document.title(),
                document.sourceType().name(),
                document.sourceUri(),
                document.status().name(),
                mapper.toJson(document.metadata()),
                timestamp(document.createdAt()),
                timestamp(document.updatedAt())
        );
        return document;
    }

    @Override
    public List<KnowledgeDocument> findByKnowledgeBaseId(UUID knowledgeBaseId) {
        return jdbcTemplate.query("""
                        SELECT id, knowledge_base_id, tenant_id, title, source_type, source_uri,
                               status, metadata_json::text AS metadata_json, created_at, updated_at
                        FROM knowledge_document
                        WHERE knowledge_base_id = ?
                        ORDER BY created_at, id
                        """,
                (rs, rowNum) -> row(rs),
                knowledgeBaseId
        );
    }

    @Override
    public Optional<KnowledgeDocument> findById(UUID id) {
        List<KnowledgeDocument> rows = jdbcTemplate.query("""
                        SELECT id, knowledge_base_id, tenant_id, title, source_type, source_uri,
                               status, metadata_json::text AS metadata_json, created_at, updated_at
                        FROM knowledge_document
                        WHERE id = ?
                        """,
                (rs, rowNum) -> row(rs),
                id
        );
        return rows.stream().findFirst();
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM knowledge_document WHERE id = ?", id);
    }

    private KnowledgeDocument row(ResultSet rs) throws java.sql.SQLException {
        return new KnowledgeDocument(
                uuid(rs, "id"),
                uuid(rs, "knowledge_base_id"),
                rs.getString("tenant_id"),
                rs.getString("title"),
                DocumentSourceType.valueOf(rs.getString("source_type")),
                rs.getString("source_uri"),
                DocumentStatus.valueOf(rs.getString("status")),
                mapper.mapFromJson(rs.getString("metadata_json")),
                instant(rs, "created_at"),
                instant(rs, "updated_at")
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
