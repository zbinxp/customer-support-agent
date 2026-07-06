package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.EvalCase;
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
public class JdbcEvalCaseStore implements EvalCaseStore {

    private final JdbcTemplate jdbcTemplate;

    public JdbcEvalCaseStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public EvalCase save(EvalCase evalCase) {
        jdbcTemplate.update("""
                        INSERT INTO eval_case (id, dataset_id, question, expected_document_id,
                                               expected_chunk_index, golden_answer, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            question = EXCLUDED.question,
                            expected_document_id = EXCLUDED.expected_document_id,
                            expected_chunk_index = EXCLUDED.expected_chunk_index,
                            golden_answer = EXCLUDED.golden_answer,
                            updated_at = EXCLUDED.updated_at
                        """,
                evalCase.id(),
                evalCase.datasetId(),
                evalCase.question(),
                evalCase.expectedDocumentId(),
                evalCase.expectedChunkIndex(),
                evalCase.goldenAnswer(),
                timestamp(evalCase.createdAt()),
                timestamp(evalCase.updatedAt())
        );
        return evalCase;
    }

    @Override
    public Optional<EvalCase> findById(UUID id) {
        List<EvalCase> rows = jdbcTemplate.query(
                "SELECT id, dataset_id, question, expected_document_id, expected_chunk_index, golden_answer, created_at, updated_at FROM eval_case WHERE id = ?",
                (rs, rowNum) -> row(rs), id
        );
        return rows.stream().findFirst();
    }

    @Override
    public List<EvalCase> findByDatasetId(UUID datasetId) {
        return jdbcTemplate.query(
                "SELECT id, dataset_id, question, expected_document_id, expected_chunk_index, golden_answer, created_at, updated_at FROM eval_case WHERE dataset_id = ? ORDER BY created_at, id",
                (rs, rowNum) -> row(rs), datasetId
        );
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM eval_case WHERE id = ?", id);
    }

    @Override
    public void deleteByDatasetId(UUID datasetId) {
        jdbcTemplate.update("DELETE FROM eval_case WHERE dataset_id = ?", datasetId);
    }

    @Override
    @Transactional
    public List<EvalCase> saveAll(List<EvalCase> cases) {
        cases.forEach(this::save);
        return List.copyOf(cases);
    }

    private EvalCase row(ResultSet rs) throws java.sql.SQLException {
        return new EvalCase(
                uuid(rs, "id"),
                uuid(rs, "dataset_id"),
                rs.getString("question"),
                uuid(rs, "expected_document_id"),
                rs.getObject("expected_chunk_index", Integer.class),
                rs.getString("golden_answer"),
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
