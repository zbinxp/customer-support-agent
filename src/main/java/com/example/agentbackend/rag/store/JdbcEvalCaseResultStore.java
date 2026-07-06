package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.EvalCaseResult;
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
public class JdbcEvalCaseResultStore implements EvalCaseResultStore {

    private final JdbcTemplate jdbcTemplate;
    private final RagStoreMapper mapper;

    public JdbcEvalCaseResultStore(JdbcTemplate jdbcTemplate, RagStoreMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public EvalCaseResult save(EvalCaseResult result) {
        jdbcTemplate.update("""
                        INSERT INTO eval_case_result (id, run_id, case_id, question, golden_answer,
                                                      retrieved_chunks, top1_hit, topk_hit, mrr, ndcg,
                                                      recall_at_k, generated_answer, faithfulness_score,
                                                      answer_relevance_score, judge_reasoning,
                                                      error_message, latency_ms, created_at)
                        VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                result.id(),
                result.runId(),
                result.caseId(),
                result.question(),
                result.goldenAnswer(),
                mapper.toJson(result.retrievedChunks()),
                result.top1Hit(),
                result.topKHit(),
                result.mrr(),
                result.ndcg(),
                result.recallAtK(),
                result.generatedAnswer(),
                result.faithfulnessScore(),
                result.answerRelevanceScore(),
                result.judgeReasoning(),
                result.errorMessage(),
                result.latencyMs(),
                timestamp(result.createdAt())
        );
        return result;
    }

    @Override
    public List<EvalCaseResult> findByRunId(UUID runId) {
        return jdbcTemplate.query("""
                        SELECT id, run_id, case_id, question, golden_answer,
                               retrieved_chunks::text AS retrieved_chunks,
                               top1_hit, topk_hit, mrr, ndcg, recall_at_k,
                               generated_answer, faithfulness_score, answer_relevance_score,
                               judge_reasoning, error_message, latency_ms, created_at
                        FROM eval_case_result
                        WHERE run_id = ?
                        ORDER BY created_at
                        """,
                (rs, rowNum) -> row(rs), runId);
    }

    @Override
    public void deleteByRunId(UUID runId) {
        jdbcTemplate.update("DELETE FROM eval_case_result WHERE run_id = ?", runId);
    }

    @SuppressWarnings("unchecked")
    private EvalCaseResult row(ResultSet rs) throws java.sql.SQLException {
        return new EvalCaseResult(
                uuid(rs, "id"),
                uuid(rs, "run_id"),
                uuid(rs, "case_id"),
                rs.getString("question"),
                rs.getString("golden_answer"),
                (List<java.util.Map<String, Object>>) mapper.mapFromJsonList(rs.getString("retrieved_chunks")),
                rs.getBoolean("top1_hit"),
                rs.getBoolean("topk_hit"),
                rs.getDouble("mrr"),
                rs.getDouble("ndcg"),
                rs.getDouble("recall_at_k"),
                rs.getString("generated_answer"),
                (Double) rs.getObject("faithfulness_score"),
                (Double) rs.getObject("answer_relevance_score"),
                rs.getString("judge_reasoning"),
                rs.getString("error_message"),
                rs.getLong("latency_ms"),
                instant(rs, "created_at")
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
