package com.example.agentbackend.workflow.support;

import com.example.agentbackend.rag.store.RagStoreMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
@ConditionalOnProperty(name = "agent.store.rag", havingValue = "jdbc")
public class JdbcTenantKnowledgeBaseConfigStore implements TenantKnowledgeBaseConfigStore {

    private final JdbcTemplate jdbcTemplate;
    private final RagStoreMapper mapper;

    public JdbcTenantKnowledgeBaseConfigStore(JdbcTemplate jdbcTemplate, RagStoreMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public TenantKnowledgeBaseConfig save(TenantKnowledgeBaseConfig config) {
        jdbcTemplate.update("""
                        INSERT INTO tenant_knowledge_base_config (
                            id, tenant_id, purpose, knowledge_base_id, enabled,
                            metadata_json, created_at, updated_at
                        )
                        VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                        ON CONFLICT (tenant_id, purpose) DO UPDATE SET
                            knowledge_base_id = EXCLUDED.knowledge_base_id,
                            enabled = EXCLUDED.enabled,
                            metadata_json = EXCLUDED.metadata_json,
                            updated_at = EXCLUDED.updated_at
                        """,
                config.id(),
                config.tenantId(),
                config.purpose(),
                config.knowledgeBaseId(),
                config.enabled(),
                mapper.toJson(config.metadata()),
                timestamp(config.createdAt()),
                timestamp(config.updatedAt())
        );
        return config;
    }

    @Override
    public java.util.Optional<TenantKnowledgeBaseConfig> findEnabled(String tenantId, String purpose) {
        List<TenantKnowledgeBaseConfig> rows = jdbcTemplate.query("""
                        SELECT id, tenant_id, purpose, knowledge_base_id, enabled,
                               metadata_json::text AS metadata_json, created_at, updated_at
                        FROM tenant_knowledge_base_config
                        WHERE tenant_id = ? AND purpose = ? AND enabled = TRUE
                        """,
                (rs, rowNum) -> row(rs),
                tenantId,
                purpose
        );
        return rows.stream().findFirst();
    }

    private TenantKnowledgeBaseConfig row(ResultSet rs) throws java.sql.SQLException {
        return new TenantKnowledgeBaseConfig(
                uuid(rs, "id"),
                rs.getString("tenant_id"),
                rs.getString("purpose"),
                uuid(rs, "knowledge_base_id"),
                rs.getBoolean("enabled"),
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
