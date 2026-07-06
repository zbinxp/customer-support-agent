package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.KnowledgeBase;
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
public class JdbcKnowledgeBaseStore implements KnowledgeBaseStore {

    private final JdbcTemplate jdbcTemplate;
    private final RagStoreMapper mapper;

    public JdbcKnowledgeBaseStore(JdbcTemplate jdbcTemplate, RagStoreMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public KnowledgeBase save(KnowledgeBase knowledgeBase) {
        jdbcTemplate.update("""
                        INSERT INTO knowledge_base (
                            id, tenant_id, name, description, metadata_json, created_at, updated_at
                        )
                        VALUES (?, ?, ?, ?, ?::jsonb, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            tenant_id = EXCLUDED.tenant_id,
                            name = EXCLUDED.name,
                            description = EXCLUDED.description,
                            metadata_json = EXCLUDED.metadata_json,
                            updated_at = EXCLUDED.updated_at
                        """,
                knowledgeBase.id(),
                knowledgeBase.tenantId(),
                knowledgeBase.name(),
                knowledgeBase.description(),
                mapper.toJson(knowledgeBase.metadata()),
                timestamp(knowledgeBase.createdAt()),
                timestamp(knowledgeBase.updatedAt())
        );
        return knowledgeBase;
    }

    @Override
    public Optional<KnowledgeBase> findById(UUID id) {
        List<KnowledgeBase> rows = jdbcTemplate.query("""
                        SELECT id, tenant_id, name, description, metadata_json::text AS metadata_json,
                               created_at, updated_at
                        FROM knowledge_base
                        WHERE id = ?
                        """,
                (rs, rowNum) -> row(rs),
                id
        );
        return rows.stream().findFirst();
    }

    @Override
    public List<KnowledgeBase> findByTenantId(String tenantId) {
        return jdbcTemplate.query("""
                        SELECT id, tenant_id, name, description, metadata_json::text AS metadata_json,
                               created_at, updated_at
                        FROM knowledge_base
                        WHERE tenant_id = ?
                        ORDER BY created_at, id
                        """,
                (rs, rowNum) -> row(rs),
                tenantId
        );
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM knowledge_base WHERE id = ?", id);
    }

    private KnowledgeBase row(ResultSet rs) throws java.sql.SQLException {
        return new KnowledgeBase(
                uuid(rs, "id"),
                rs.getString("tenant_id"),
                rs.getString("name"),
                rs.getString("description"),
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
