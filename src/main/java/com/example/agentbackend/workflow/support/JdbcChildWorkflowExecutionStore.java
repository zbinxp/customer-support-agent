package com.example.agentbackend.workflow.support;

import com.example.agentbackend.store.AgentRunPersistenceMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
@ConditionalOnProperty(name = "agent.store.agent-run", havingValue = "jdbc")
public class JdbcChildWorkflowExecutionStore implements ChildWorkflowExecutionStore {

    private final JdbcTemplate jdbcTemplate;
    private final AgentRunPersistenceMapper mapper;

    public JdbcChildWorkflowExecutionStore(JdbcTemplate jdbcTemplate, AgentRunPersistenceMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public ChildWorkflowExecution save(ChildWorkflowExecution execution) {
        jdbcTemplate.update("""
                        INSERT INTO agent_child_workflow_execution (
                            id, parent_run_id, sequence_index, workflow_name, intent_type, status,
                            input_json, output_json, facts_json, error_message, started_at,
                            completed_at, created_at, updated_at
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            workflow_name = EXCLUDED.workflow_name,
                            intent_type = EXCLUDED.intent_type,
                            status = EXCLUDED.status,
                            input_json = EXCLUDED.input_json,
                            output_json = EXCLUDED.output_json,
                            facts_json = EXCLUDED.facts_json,
                            error_message = EXCLUDED.error_message,
                            completed_at = EXCLUDED.completed_at,
                            updated_at = EXCLUDED.updated_at
                        """,
                execution.id(),
                execution.parentRunId(),
                execution.sequenceIndex(),
                execution.workflowName(),
                execution.intentType().name(),
                execution.status().name(),
                mapper.toJson(execution.input()),
                mapper.toJson(execution.output()),
                mapper.toJson(execution.facts()),
                execution.errorMessage(),
                timestamp(execution.startedAt()),
                timestamp(execution.completedAt()),
                timestamp(execution.createdAt()),
                timestamp(execution.updatedAt())
        );
        return execution;
    }

    @Override
    public List<ChildWorkflowExecution> findByParentRunId(UUID parentRunId) {
        return jdbcTemplate.query("""
                        SELECT id, parent_run_id, sequence_index, workflow_name, intent_type, status,
                               input_json::text AS input_json, output_json::text AS output_json,
                               facts_json::text AS facts_json, error_message, started_at,
                               completed_at, created_at, updated_at
                        FROM agent_child_workflow_execution
                        WHERE parent_run_id = ?
                        ORDER BY sequence_index, created_at, id
                        """,
                (rs, rowNum) -> row(rs),
                parentRunId
        );
    }

    private ChildWorkflowExecution row(ResultSet rs) throws java.sql.SQLException {
        return new ChildWorkflowExecution(
                uuid(rs, "id"),
                uuid(rs, "parent_run_id"),
                rs.getInt("sequence_index"),
                rs.getString("workflow_name"),
                SupportIntentType.valueOf(rs.getString("intent_type")),
                ChildWorkflowExecutionStatus.valueOf(rs.getString("status")),
                mapper.contextFromJson(rs.getString("input_json")),
                mapper.contextFromJson(rs.getString("output_json")),
                mapper.contextFromJson(rs.getString("facts_json")),
                rs.getString("error_message"),
                instant(rs, "started_at"),
                instant(rs, "completed_at"),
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
