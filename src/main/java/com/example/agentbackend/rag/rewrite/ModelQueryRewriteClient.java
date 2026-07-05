package com.example.agentbackend.rag.rewrite;

import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.MessageRole;
import com.example.agentbackend.model.ChatModelRequest;
import com.example.agentbackend.model.ModelClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class ModelQueryRewriteClient implements QueryRewriteClient {

    private final ModelClient modelClient;
    private final ObjectMapper objectMapper;

    public ModelQueryRewriteClient(ModelClient modelClient, ObjectMapper objectMapper) {
        this.modelClient = modelClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public QueryRewriteResult rewrite(QueryRewriteRequest request) {
        String originalQuery = request.originalQuery() == null ? "" : request.originalQuery().trim();
        if (originalQuery.isBlank()) {
            return failed(originalQuery, "blank_query", false);
        }

        try {
            Message systemMessage = new Message(
                    UUID.randomUUID(),
                    safeConversationId(request),
                    MessageRole.SYSTEM,
                    "Rewrite the user's question into a concise retrieval query. Return only JSON with fields rewrittenQuery, reason, expandedTerms.",
                    Map.of("messageType", "query-rewrite-system"),
                    Instant.now()
            );
            Message userMessage = new Message(
                    UUID.randomUUID(),
                    safeConversationId(request),
                    MessageRole.USER,
                    buildPrompt(request),
                    Map.of("messageType", "query-rewrite-prompt"),
                    Instant.now()
            );
            String content = modelClient.chat(new ChatModelRequest(
                    safeConversationId(request).toString(),
                    List.of(systemMessage, userMessage)
            )).content();
            return parseModelResponse(originalQuery, content);
        } catch (RuntimeException exception) {
            return failed(originalQuery, "model_rewrite_failed:" + exception.getClass().getSimpleName(), true);
        }
    }

    private QueryRewriteResult parseModelResponse(String originalQuery, String content) {
        try {
            JsonNode root = objectMapper.readTree(extractJson(content));
            String rewrittenQuery = root.path("rewrittenQuery").asText("").trim();
            String reason = root.path("reason").asText("model_rewrite");
            List<String> expandedTerms = readExpandedTerms(root.path("expandedTerms"));
            List<String> rewrittenQueries = readExpandedTerms(root.path("rewrittenQueries"));
            if (rewrittenQueries.isEmpty() && !rewrittenQuery.isBlank()) {
                rewrittenQueries = List.of(rewrittenQuery);
            }
            return new QueryRewriteResult(
                    originalQuery,
                    rewrittenQuery,
                    rewrittenQueries,
                    "model",
                    reason,
                    expandedTerms,
                    readExpandedTerms(root.path("intents")),
                    readExpandedTerms(root.path("matchedRules")),
                    true
            );
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException exception) {
            return failed(originalQuery, "model_response_not_json", true);
        }
    }

    private List<String> readExpandedTerms(JsonNode node) {
        if (!node.isArray()) {
            return List.of();
        }
        java.util.ArrayList<String> terms = new java.util.ArrayList<>();
        node.forEach(item -> {
            String value = item.asText("").trim();
            if (!value.isBlank()) {
                terms.add(value);
            }
        });
        return List.copyOf(terms);
    }

    private String extractJson(String content) {
        if (content == null) {
            return "";
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start == -1 || end == -1 || end <= start) {
            return content;
        }
        return content.substring(start, end + 1);
    }

    private String buildPrompt(QueryRewriteRequest request) {
        return """
                Original query:
                %s

                Tenant id:
                %s

                Recent messages:
                %s

                Rules:
                - Preserve the user's intent.
                - Expand business synonyms when useful.
                - Do not answer the question.
                - Return only JSON.
                """.formatted(
                request.originalQuery(),
                request.tenantId() == null ? "" : request.tenantId(),
                request.recentMessages() == null ? List.of() : request.recentMessages()
        );
    }

    private QueryRewriteResult failed(String originalQuery, String reason, boolean modelAttempted) {
        return new QueryRewriteResult(originalQuery, "", "model_unavailable", reason, List.of(), modelAttempted);
    }

    private UUID safeConversationId(QueryRewriteRequest request) {
        return request.conversationId() == null ? new UUID(0, 0) : request.conversationId();
    }
}
