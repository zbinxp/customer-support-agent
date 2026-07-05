package com.example.agentbackend.store;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.domain.RunEvent;
import com.example.agentbackend.domain.RunEventType;
import com.example.agentbackend.domain.ToolCall;
import com.example.agentbackend.domain.ToolCallStatus;
import com.example.agentbackend.domain.ToolRiskLevel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
@ConditionalOnProperty(
        name = "agent.store.agent-run",
        havingValue = "jdbc"
)
public class JdbcAgentRunStore implements AgentRunStore {

    private final JdbcTemplate jdbcTemplate;
    private final AgentRunPersistenceMapper mapper;

    public JdbcAgentRunStore(JdbcTemplate jdbcTemplate, AgentRunPersistenceMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public AgentRun save(AgentRun run) {
        jdbcTemplate.update("""
                        INSERT INTO agent_run (
                            id, conversation_id, user_id, status, user_input, final_answer,
                            usage_json, context_json, created_at, updated_at, completed_at
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            conversation_id = EXCLUDED.conversation_id,
                            user_id = EXCLUDED.user_id,
                            status = EXCLUDED.status,
                            user_input = EXCLUDED.user_input,
                            final_answer = EXCLUDED.final_answer,
                            usage_json = EXCLUDED.usage_json,
                            context_json = EXCLUDED.context_json,
                            updated_at = EXCLUDED.updated_at,
                            completed_at = EXCLUDED.completed_at
                        """,
                run.id(),
                run.conversationId(),
                run.userId(),
                run.status().name(),
                run.userInput(),
                run.finalAnswer(),
                run.usage() == null ? null : mapper.toJson(run.usage()),
                mapper.toJson(run.context() == null ? Map.of() : run.context()),
                timestamp(run.createdAt()),
                timestamp(run.updatedAt()),
                timestamp(run.completedAt())
        );

        jdbcTemplate.update("DELETE FROM agent_tool_call WHERE run_id = ?", run.id());
        for (ToolCall toolCall : run.toolCalls()) {
            jdbcTemplate.update("""
                            INSERT INTO agent_tool_call (
                                id, run_id, tool_name, risk_level, status, input_json, output_json,
                                error_message, requested_at, approved_at, completed_at
                            )
                            VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?)
                            """,
                    toolCall.id(),
                    toolCall.runId(),
                    toolCall.toolName(),
                    toolCall.riskLevel().name(),
                    toolCall.status().name(),
                    mapper.toJson(toolCall.input() == null ? Map.of() : toolCall.input()),
                    mapper.toJson(toolCall.output() == null ? Map.of() : toolCall.output()),
                    toolCall.errorMessage(),
                    timestamp(toolCall.requestedAt()),
                    timestamp(toolCall.approvedAt()),
                    timestamp(toolCall.completedAt())
            );
        }

        jdbcTemplate.update("DELETE FROM agent_run_event WHERE run_id = ?", run.id());
        for (RunEvent event : run.events()) {
            jdbcTemplate.update("""
                            INSERT INTO agent_run_event (
                                id, run_id, event_type, message, payload_json, created_at
                            )
                            VALUES (?, ?, ?, ?, ?::jsonb, ?)
                            """,
                    event.id(),
                    event.runId(),
                    event.type().name(),
                    event.message(),
                    mapper.toJson(event.payload() == null ? Map.of() : event.payload()),
                    timestamp(event.createdAt())
            );
        }
        return run;
    }

    @Override
    public Optional<AgentRun> findById(UUID id) {
        List<AgentRunRow> rows = jdbcTemplate.query(
                """
                        SELECT id, conversation_id, user_id, status, user_input, final_answer,
                               usage_json::text AS usage_json, context_json::text AS context_json,
                               created_at, updated_at, completed_at
                        FROM agent_run
                        WHERE id = ?
                        """,
                (rs, rowNum) -> runRow(rs),
                id
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        AgentRunRow row = rows.get(0);
        return Optional.of(new AgentRun(
                row.id(),
                row.conversationId(),
                row.userId(),
                row.status(),
                row.userInput(),
                row.finalAnswer(),
                findToolCalls(row.id()),
                findEvents(row.id()),
                row.usage(),
                row.context(),
                row.createdAt(),
                row.updatedAt(),
                row.completedAt()
        ));
    }

    @Override
    public List<AgentRun> findRecent(int limit) {
        return jdbcTemplate.query(
                """
                        SELECT id, conversation_id, user_id, status, user_input, final_answer,
                               usage_json::text AS usage_json, context_json::text AS context_json,
                               created_at, updated_at, completed_at
                        FROM agent_run
                        ORDER BY created_at DESC, id
                        LIMIT ?
                        """,
                (rs, rowNum) -> {
                    AgentRunRow row = runRow(rs);
                    return new AgentRun(
                            row.id(),
                            row.conversationId(),
                            row.userId(),
                            row.status(),
                            row.userInput(),
                            row.finalAnswer(),
                            findToolCalls(row.id()),
                            findEvents(row.id()),
                            row.usage(),
                            row.context(),
                            row.createdAt(),
                            row.updatedAt(),
                            row.completedAt()
                    );
                },
                Math.max(0, limit)
        );
    }

    private List<ToolCall> findToolCalls(UUID runId) {
        return jdbcTemplate.query(
                """
                        SELECT id, run_id, tool_name, risk_level, status,
                               input_json::text AS input_json, output_json::text AS output_json,
                               error_message, requested_at, approved_at, completed_at
                        FROM agent_tool_call
                        WHERE run_id = ?
                        ORDER BY requested_at, id
                        """,
                (rs, rowNum) -> new ToolCall(
                        uuid(rs, "id"),
                        uuid(rs, "run_id"),
                        rs.getString("tool_name"),
                        ToolRiskLevel.valueOf(rs.getString("risk_level")),
                        ToolCallStatus.valueOf(rs.getString("status")),
                        mapper.contextFromJson(rs.getString("input_json")),
                        mapper.contextFromJson(rs.getString("output_json")),
                        rs.getString("error_message"),
                        instant(rs, "requested_at"),
                        instant(rs, "approved_at"),
                        instant(rs, "completed_at")
                ),
                runId
        );
    }

    private List<RunEvent> findEvents(UUID runId) {
        return jdbcTemplate.query(
                """
                        SELECT id, run_id, event_type, message, payload_json::text AS payload_json, created_at
                        FROM agent_run_event
                        WHERE run_id = ?
                        ORDER BY created_at, id
                        """,
                (rs, rowNum) -> new RunEvent(
                        uuid(rs, "id"),
                        uuid(rs, "run_id"),
                        RunEventType.valueOf(rs.getString("event_type")),
                        rs.getString("message"),
                        mapper.contextFromJson(rs.getString("payload_json")),
                        instant(rs, "created_at")
                ),
                runId
        );
    }

    private AgentRunRow runRow(ResultSet rs) throws java.sql.SQLException {
        return new AgentRunRow(
                uuid(rs, "id"),
                uuid(rs, "conversation_id"),
                rs.getString("user_id"),
                AgentRunStatus.valueOf(rs.getString("status")),
                rs.getString("user_input"),
                rs.getString("final_answer"),
                mapper.usageFromJson(rs.getString("usage_json")),
                mapper.contextFromJson(rs.getString("context_json")),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                instant(rs, "completed_at")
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

    private record AgentRunRow(
            UUID id,
            UUID conversationId,
            String userId,
            AgentRunStatus status,
            String userInput,
            String finalAnswer,
            ModelUsage usage,
            Map<String, Object> context,
            Instant createdAt,
            Instant updatedAt,
            Instant completedAt
    ) {
    }
}
