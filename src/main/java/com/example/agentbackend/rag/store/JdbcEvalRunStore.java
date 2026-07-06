package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.EvalRun;
import com.example.agentbackend.rag.domain.EvalRunStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
@ConditionalOnProperty(name = "agent.store.rag", havingValue = "jdbc")
public class JdbcEvalRunStore implements EvalRunStore {

    private final JdbcTemplate jdbcTemplate;
    private final RagStoreMapper mapper;

    public JdbcEvalRunStore(JdbcTemplate jdbcTemplate, RagStoreMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public EvalRun save(EvalRun run) {
        String kbIds = run.knowledgeBaseIds() == null ? null
                : "{" + run.knowledgeBaseIds().stream().map(UUID::toString).collect(Collectors.joining(",")) + "}";
        jdbcTemplate.update("""
                        INSERT INTO eval_run (id, dataset_id, tenant_id, name, knowledge_base_ids,
                                              status, config, metrics, total_cases, passed_cases,
                                              failed_cases, duration_ms, created_at, completed_at)
                        VALUES (?, ?, ?, ?, ?::uuid[], ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            status = EXCLUDED.status,
                            config = EXCLUDED.config,
                            metrics = EXCLUDED.metrics,
                            total_cases = EXCLUDED.total_cases,
                            passed_cases = EXCLUDED.passed_cases,
                            failed_cases = EXCLUDED.failed_cases,
                            duration_ms = EXCLUDED.duration_ms,
                            completed_at = EXCLUDED.completed_at
                        """,
                run.id(),
                run.datasetId(),
                run.tenantId(),
                run.name(),
                kbIds,
                run.status().name(),
                mapper.toJson(run.config()),
                mapper.toJson(run.metrics()),
                run.totalCases(),
                run.passedCases(),
                run.failedCases(),
                run.durationMs(),
                timestamp(run.createdAt()),
                timestamp(run.completedAt())
        );
        return run;
    }

    @Override
    public Optional<EvalRun> findById(UUID id) {
        List<EvalRun> rows = jdbcTemplate.query(selectSql() + " WHERE r.id = ?",
                (rs, rowNum) -> row(rs), id);
        return rows.stream().findFirst();
    }

    @Override
    public List<EvalRun> findByDatasetId(UUID datasetId) {
        return jdbcTemplate.query(selectSql() + " WHERE r.dataset_id = ? ORDER BY r.created_at DESC",
                (rs, rowNum) -> row(rs), datasetId);
    }

    @Override
    public List<EvalRun> findAll(String tenantId, UUID datasetId, String status,
                                  String from, String to, String sort, int page, int size) {
        StringBuilder sql = new StringBuilder(selectSql() + " WHERE r.tenant_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(tenantId);

        if (datasetId != null) {
            sql.append(" AND r.dataset_id = ?");
            params.add(datasetId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND r.status = ?");
            params.add(status);
        }
        if (from != null && !from.isBlank()) {
            sql.append(" AND r.created_at >= ?::timestamp");
            params.add(from);
        }
        if (to != null && !to.isBlank()) {
            sql.append(" AND r.created_at <= ?::timestamp");
            params.add(to);
        }

        // Sort
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            String field = switch (parts[0]) {
                case "created_at" -> "r.created_at";
                case "status" -> "r.status";
                case "name" -> "r.name";
                default -> "r.created_at";
            };
            String dir = parts.length > 1 && "asc".equalsIgnoreCase(parts[1]) ? "ASC" : "DESC";
            sql.append(" ORDER BY ").append(field).append(" ").append(dir);
        } else {
            sql.append(" ORDER BY r.created_at DESC");
        }

        sql.append(" LIMIT ? OFFSET ?");
        params.add(size);
        params.add(page * size);

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> row(rs), params.toArray());
    }

    @Override
    public int countAll(String tenantId, UUID datasetId, String status, String from, String to) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM eval_run r WHERE r.tenant_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(tenantId);

        if (datasetId != null) {
            sql.append(" AND r.dataset_id = ?");
            params.add(datasetId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND r.status = ?");
            params.add(status);
        }
        if (from != null && !from.isBlank()) {
            sql.append(" AND r.created_at >= ?::timestamp");
            params.add(from);
        }
        if (to != null && !to.isBlank()) {
            sql.append(" AND r.created_at <= ?::timestamp");
            params.add(to);
        }

        Integer count = jdbcTemplate.queryForObject(sql.toString(), Integer.class, params.toArray());
        return count == null ? 0 : count;
    }

    @Override
    public Optional<EvalRun> findRunningByDatasetId(UUID datasetId) {
        List<EvalRun> rows = jdbcTemplate.query(
                selectSql() + " WHERE r.dataset_id = ? AND r.status = 'RUNNING' LIMIT 1",
                (rs, rowNum) -> row(rs), datasetId);
        return rows.stream().findFirst();
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM eval_run WHERE id = ?", id);
    }

    private String selectSql() {
        return """
                SELECT r.id, r.dataset_id, r.tenant_id, r.name, r.knowledge_base_ids,
                       r.status, r.config::text AS config, r.metrics::text AS metrics,
                       r.total_cases, r.passed_cases, r.failed_cases, r.duration_ms,
                       r.created_at, r.completed_at
                FROM eval_run r
                """;
    }

    @SuppressWarnings("unchecked")
    private EvalRun row(ResultSet rs) throws java.sql.SQLException {
        java.sql.Array kbArray = rs.getArray("knowledge_base_ids");
        List<UUID> kbIds = List.of();
        if (kbArray != null) {
            Object[] items = (Object[]) kbArray.getArray();
            kbIds = new ArrayList<>();
            for (Object item : items) {
                if (item instanceof UUID uuid) {
                    kbIds.add(uuid);
                } else if (item instanceof String s) {
                    kbIds.add(UUID.fromString(s));
                }
            }
        }
        return new EvalRun(
                uuid(rs, "id"),
                uuid(rs, "dataset_id"),
                rs.getString("tenant_id"),
                rs.getString("name"),
                kbIds,
                EvalRunStatus.valueOf(rs.getString("status")),
                mapper.mapFromJson(rs.getString("config")),
                mapper.mapFromJson(rs.getString("metrics")),
                rs.getInt("total_cases"),
                rs.getInt("passed_cases"),
                rs.getInt("failed_cases"),
                rs.getLong("duration_ms"),
                instant(rs, "created_at"),
                instant(rs, "completed_at")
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
