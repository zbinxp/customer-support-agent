package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.EvalDataset;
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
public class JdbcEvalDatasetStore implements EvalDatasetStore {

    private final JdbcTemplate jdbcTemplate;
    private final RagStoreMapper mapper;

    public JdbcEvalDatasetStore(JdbcTemplate jdbcTemplate, RagStoreMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public EvalDataset save(EvalDataset dataset) {
        jdbcTemplate.update("""
                        INSERT INTO eval_dataset (id, name, description, tenant_id, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            name = EXCLUDED.name,
                            description = EXCLUDED.description,
                            updated_at = EXCLUDED.updated_at
                        """,
                dataset.id(),
                dataset.name(),
                dataset.description(),
                dataset.tenantId(),
                timestamp(dataset.createdAt()),
                timestamp(dataset.updatedAt())
        );
        return dataset;
    }

    @Override
    public Optional<EvalDataset> findById(UUID id) {
        List<EvalDataset> rows = jdbcTemplate.query(
                "SELECT id, name, description, tenant_id, created_at, updated_at FROM eval_dataset WHERE id = ?",
                (rs, rowNum) -> row(rs), id
        );
        return rows.stream().findFirst();
    }

    @Override
    public List<EvalDataset> findByTenantId(String tenantId) {
        return jdbcTemplate.query(
                "SELECT id, name, description, tenant_id, created_at, updated_at FROM eval_dataset WHERE tenant_id = ? ORDER BY created_at, id",
                (rs, rowNum) -> row(rs), tenantId
        );
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM eval_dataset WHERE id = ?", id);
    }

    private EvalDataset row(ResultSet rs) throws java.sql.SQLException {
        return new EvalDataset(
                uuid(rs, "id"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("tenant_id"),
                instant(rs, "created_at"),
                instant(rs, "updated_at")
        );
    }

    private Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private Instant instant(ResultSet rs, String column) throws java.sql.SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toInstant();
    }

    private UUID uuid(ResultSet rs, String column) throws java.sql.SQLException {
        Object value = rs.getObject(column);
        return value == null ? null : (UUID) value;
    }
}
