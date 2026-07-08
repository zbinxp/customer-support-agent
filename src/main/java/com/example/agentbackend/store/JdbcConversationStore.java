package com.example.agentbackend.store;

import com.example.agentbackend.domain.Conversation;
import com.example.agentbackend.domain.Message;
import com.example.agentbackend.service.ConversationSummary;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@ConditionalOnProperty(name = "agent.store.conversation", havingValue = "jdbc", matchIfMissing = true)
public class JdbcConversationStore implements ConversationStore {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public JdbcConversationStore(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public Conversation save(Conversation conversation) {
        String messagesJson = writeMessages(conversation.messages());
        jdbcTemplate.update("""
                INSERT INTO conversations (id, tenant_id, user_id, title, messages, model_provider_id, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET
                    tenant_id = EXCLUDED.tenant_id,
                    user_id = EXCLUDED.user_id,
                    title = EXCLUDED.title,
                    messages = EXCLUDED.messages,
                    model_provider_id = EXCLUDED.model_provider_id,
                    updated_at = EXCLUDED.updated_at
                """,
                ps -> {
                    ps.setObject(1, conversation.id());
                    ps.setString(2, conversation.tenantId());
                    ps.setString(3, conversation.userId());
                    ps.setString(4, conversation.title());
                    ps.setString(5, messagesJson);
                    if (conversation.modelProviderId() != null) {
                        ps.setObject(6, conversation.modelProviderId());
                    } else {
                        ps.setNull(6, java.sql.Types.OTHER);
                    }
                    ps.setTimestamp(7, Timestamp.from(conversation.createdAt()));
                    ps.setTimestamp(8, Timestamp.from(conversation.updatedAt()));
                }
        );
        return conversation;
    }

    @Override
    public Optional<Conversation> findById(UUID id) {
        List<Conversation> results = jdbcTemplate.query(
                "SELECT id, tenant_id, user_id, title, messages, model_provider_id, created_at, updated_at FROM conversations WHERE id = ?",
                this::mapRow,
                id
        );
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    @Override
    public List<ConversationSummary> findByTenantId(String tenantId) {
        List<Conversation> all = jdbcTemplate.query(
                "SELECT id, tenant_id, user_id, title, messages, model_provider_id, created_at, updated_at FROM conversations WHERE tenant_id = ? ORDER BY updated_at DESC",
                this::mapRow,
                tenantId
        );
        return all.stream()
                .map(c -> {
                    int msgCount = c.messages().size();
                    String lastPreview = msgCount > 0
                            ? c.messages().get(msgCount - 1).content().replaceAll("\\s+", " ").trim()
                            : "";
                    if (lastPreview.length() > 100) {
                        lastPreview = lastPreview.substring(0, 100) + "...";
                    }
                    return new ConversationSummary(
                            c.id(), c.tenantId(), c.userId(), c.title(),
                            msgCount, lastPreview, c.createdAt(), c.updatedAt()
                    );
                })
                .sorted(Comparator.comparing(ConversationSummary::updatedAt).reversed())
                .toList();
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM conversations WHERE id = ?", id);
    }

    private Conversation mapRow(ResultSet rs, int rowNum) throws java.sql.SQLException {
        String messagesJson = rs.getString("messages");
        List<Message> messages = readMessages(messagesJson);
        UUID modelProviderId = rs.getObject("model_provider_id", UUID.class);
        return new Conversation(
                rs.getObject("id", UUID.class),
                rs.getString("tenant_id"),
                rs.getString("user_id"),
                rs.getString("title"),
                messages,
                modelProviderId,
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()
        );
    }

    private String writeMessages(List<Message> messages) {
        try {
            return objectMapper.writeValueAsString(messages);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize messages", e);
        }
    }

    private List<Message> readMessages(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Message>>() {});
        } catch (Exception e) {
            throw new RuntimeException("Failed to deserialize messages", e);
        }
    }
}
