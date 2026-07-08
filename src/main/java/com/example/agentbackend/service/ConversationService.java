package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.domain.Conversation;
import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.MessageRole;
import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.domain.RunEvent;
import com.example.agentbackend.domain.RunEventType;
import com.example.agentbackend.model.ChatModelRequest;
import com.example.agentbackend.model.ChatModelResponse;
import com.example.agentbackend.model.ModelClient;
import com.example.agentbackend.model.ModelClientFactory;
import com.example.agentbackend.model.ModelProvider;
import com.example.agentbackend.model.ModelProviderService;
import com.example.agentbackend.rag.service.KnowledgeBaseService;
import com.example.agentbackend.rag.service.KnowledgeSearchResponse;
import com.example.agentbackend.rag.service.KnowledgeSearchResult;
import com.example.agentbackend.rag.service.KnowledgeSearchTrace;
import com.example.agentbackend.store.ConversationStore;
import com.example.agentbackend.store.AgentRunStore;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ConversationService {

    private final ConversationStore conversationStore;
    private final AgentRunStore agentRunStore;
    private final ModelClient modelClient;
    private final ModelClientFactory modelClientFactory;
    private final ModelProviderService modelProviderService;
    private final AgentMetricsService agentMetricsService;
    private final KnowledgeBaseService knowledgeBaseService;

    public ConversationService(
            ConversationStore conversationStore,
            AgentRunStore agentRunStore,
            ModelClient modelClient,
            ModelClientFactory modelClientFactory,
            ModelProviderService modelProviderService,
            AgentMetricsService agentMetricsService,
            KnowledgeBaseService knowledgeBaseService
    ) {
        this.conversationStore = conversationStore;
        this.agentRunStore = agentRunStore;
        this.modelClient = modelClient;
        this.modelClientFactory = modelClientFactory;
        this.modelProviderService = modelProviderService;
        this.agentMetricsService = agentMetricsService;
        this.knowledgeBaseService = knowledgeBaseService;
    }

    private ModelClient resolveClient(Conversation conversation) {
        if (conversation.modelProviderId() != null) {
            ModelProvider provider = modelProviderService.getProvider(conversation.modelProviderId());
            return modelClientFactory.createClient(provider);
        }
        return modelClient;
    }

    public Conversation createConversation(String tenantId, String userId, String title, UUID modelProviderId) {
        Instant now = Instant.now();
        Conversation conversation = new Conversation(
                UUID.randomUUID(),
                tenantId,
                userId,
                title,
                List.of(),
                modelProviderId,
                now,
                now
        );
        return conversationStore.save(conversation);
    }

    public List<ConversationSummary> listByTenantId(String tenantId) {
        return conversationStore.findByTenantId(tenantId);
    }

    public Conversation getConversation(UUID id) {
        return conversationStore.findById(id)
                .orElseThrow(() -> new ConversationNotFoundException(id));
    }

    public void deleteConversation(UUID id) {
        conversationStore.findById(id)
                .orElseThrow(() -> new ConversationNotFoundException(id));
        conversationStore.deleteById(id);
    }

    public SendMessageResult sendMessage(UUID conversationId, String content, UUID modelProviderId) {
        Conversation conversation = conversationStore.findById(conversationId)
                .orElseThrow(() -> new ConversationNotFoundException(conversationId));

        // Auto-set title from first message
        if ("新对话".equals(conversation.title()) && conversation.messages().isEmpty()) {
            String newTitle = content.length() > 80 ? content.substring(0, 80) + "..." : content;
            conversation = new Conversation(
                    conversation.id(), conversation.tenantId(), conversation.userId(),
                    newTitle, conversation.messages(),
                    modelProviderId != null ? modelProviderId : conversation.modelProviderId(),
                    conversation.createdAt(), conversation.updatedAt()
            );
        } else if (modelProviderId != null && !modelProviderId.equals(conversation.modelProviderId())) {
            conversation = new Conversation(
                    conversation.id(), conversation.tenantId(), conversation.userId(),
                    conversation.title(), conversation.messages(),
                    modelProviderId,
                    conversation.createdAt(), conversation.updatedAt()
            );
        }

        Instant startedAt = Instant.now();
        Message userMessage = new Message(
                UUID.randomUUID(),
                conversation.id(),
                MessageRole.USER,
                content,
                Map.of(),
                startedAt
        );
        List<Message> messagesWithUserInput = append(conversation.messages(), userMessage);

        AgentRun runningRun = new AgentRun(
                UUID.randomUUID(),
                conversation.id(),
                conversation.userId(),
                AgentRunStatus.RUNNING,
                content,
                null,
                List.of(),
                List.of(),
                null,
                Map.of(),
                startedAt,
                startedAt,
                null
        );
        runningRun = withEvents(runningRun, List.of(
                runEvent(runningRun.id(), RunEventType.RUN_STARTED, "Agent run started", Map.of()),
                runEvent(runningRun.id(), RunEventType.MODEL_CALL_STARTED, "Model call started", Map.of())
        ));
        agentRunStore.save(runningRun);

        ChatModelResponse modelResponse = resolveClient(conversation).chat(new ChatModelRequest(
                conversation.id().toString(),
                messagesWithUserInput
        ));

        Instant completedAt = Instant.now();
        Message assistantMessage = new Message(
                UUID.randomUUID(),
                conversation.id(),
                MessageRole.ASSISTANT,
                modelResponse.content(),
                Map.of("runId", runningRun.id().toString()),
                completedAt
        );
        Conversation updatedConversation = new Conversation(
                conversation.id(),
                conversation.tenantId(),
                conversation.userId(),
                conversation.title(),
                append(messagesWithUserInput, assistantMessage),
                conversation.modelProviderId(),
                conversation.createdAt(),
                completedAt
        );
        conversationStore.save(updatedConversation);

        AgentRun completedRun = new AgentRun(
                runningRun.id(),
                runningRun.conversationId(),
                runningRun.userId(),
                AgentRunStatus.COMPLETED,
                runningRun.userInput(),
                modelResponse.content(),
                runningRun.toolCalls(),
                append(runningRun.events(), List.of(
                        runEvent(runningRun.id(), RunEventType.MODEL_CALL_COMPLETED, "Model call completed", Map.of(
                                "model", modelResponse.usage().model(),
                                "latencyMs", modelResponse.usage().latencyMs()
                        )),
                        runEvent(runningRun.id(), RunEventType.RUN_COMPLETED, "Agent run completed", Map.of())
                )),
                modelResponse.usage(),
                runningRun.context(),
                runningRun.createdAt(),
                completedAt,
                completedAt
        );
        agentRunStore.save(completedRun);
        agentMetricsService.recordAgentRun(
                completedRun.status(),
                Duration.between(completedRun.createdAt(), completedRun.completedAt())
        );

        return new SendMessageResult(updatedConversation, userMessage, assistantMessage, completedRun);
    }

    public RagMessageResult sendRagMessage(UUID conversationId, UUID knowledgeBaseId, String query, int topK, UUID modelProviderId) {
        Conversation conversation = conversationStore.findById(conversationId)
                .orElseThrow(() -> new ConversationNotFoundException(conversationId));

        // Auto-set title from first message
        if ("新对话".equals(conversation.title()) && conversation.messages().isEmpty()) {
            String newTitle = query.length() > 80 ? query.substring(0, 80) + "..." : query;
            conversation = new Conversation(
                    conversation.id(), conversation.tenantId(), conversation.userId(),
                    newTitle, conversation.messages(),
                    modelProviderId != null ? modelProviderId : conversation.modelProviderId(),
                    conversation.createdAt(), conversation.updatedAt()
            );
        } else if (modelProviderId != null && !modelProviderId.equals(conversation.modelProviderId())) {
            conversation = new Conversation(
                    conversation.id(), conversation.tenantId(), conversation.userId(),
                    conversation.title(), conversation.messages(),
                    modelProviderId,
                    conversation.createdAt(), conversation.updatedAt()
            );
        }

        Instant startedAt = Instant.now();
        Message userMessage = new Message(
                UUID.randomUUID(),
                conversation.id(),
                MessageRole.USER,
                query,
                Map.of("messageType", "rag", "knowledgeBaseId", knowledgeBaseId.toString()),
                startedAt
        );
        List<Message> messagesWithUserInput = append(conversation.messages(), userMessage);

        AgentRun runningRun = new AgentRun(
                UUID.randomUUID(),
                conversation.id(),
                conversation.userId(),
                AgentRunStatus.RUNNING,
                query,
                null,
                List.of(),
                List.of(),
                null,
                Map.of("messageType", "rag", "knowledgeBaseId", knowledgeBaseId.toString(), "topK", topK),
                startedAt,
                startedAt,
                null
        );
        runningRun = withEvents(runningRun, List.of(
                runEvent(runningRun.id(), RunEventType.RUN_STARTED, "RAG run started", Map.of(
                        "knowledgeBaseId", knowledgeBaseId.toString(),
                        "topK", topK
                ))
        ));
        agentRunStore.save(runningRun);

        KnowledgeSearchResponse searchResponse = knowledgeBaseService.searchWithTrace(
                knowledgeBaseId,
                conversation.tenantId(),
                query,
                topK,
                conversation.id(),
                recentMessageContents(conversation)
        );
        List<KnowledgeSearchResult> retrieved = searchResponse.results();
        List<RagCitation> citations = retrieved.stream()
                .map(this::toCitation)
                .toList();

        ChatModelResponse modelResponse = null;
        String finalAnswer;
        List<RunEvent> completionEvents;
        if (retrieved.isEmpty()) {
            finalAnswer = "无法从知识库确认该问题。";
            completionEvents = List.of(
                    runEvent(runningRun.id(), RunEventType.RUN_COMPLETED, "RAG run completed without retrieved context", Map.of(
                            "citationCount", 0,
                            "originalQuery", searchResponse.trace().originalQuery(),
                            "rewrittenQuery", searchResponse.trace().rewrittenQuery()
                    ))
            );
        } else {
            String prompt = buildRagPrompt(query, retrieved);
            Message systemMessage = new Message(
                    UUID.randomUUID(),
                    conversation.id(),
                    MessageRole.SYSTEM,
                    "You are a RAG assistant. Answer only from the provided context. If the context is insufficient, say you cannot confirm from the knowledge base.",
                    Map.of("messageType", "rag-system"),
                    startedAt
            );
            Message promptMessage = new Message(
                    UUID.randomUUID(),
                    conversation.id(),
                    MessageRole.USER,
                    prompt,
                    Map.of("messageType", "rag-prompt"),
                    Instant.now()
            );
            AgentRun modelRun = withEvents(runningRun, append(runningRun.events(), runEvent(
                    runningRun.id(),
                    RunEventType.MODEL_CALL_STARTED,
                    "RAG model call started",
                    Map.of("citationCount", citations.size())
            )));
            agentRunStore.save(modelRun);
            runningRun = modelRun;

            modelResponse = resolveClient(conversation).chat(new ChatModelRequest(
                    conversation.id().toString(),
                    List.of(systemMessage, promptMessage)
            ));
            finalAnswer = appendCitationText(modelResponse.content(), citations);
            completionEvents = List.of(
                    runEvent(runningRun.id(), RunEventType.MODEL_CALL_COMPLETED, "RAG model call completed", Map.of(
                            "model", modelResponse.usage().model(),
                            "latencyMs", modelResponse.usage().latencyMs()
                    )),
                    runEvent(runningRun.id(), RunEventType.RUN_COMPLETED, "RAG run completed", Map.of(
                            "citationCount", citations.size(),
                            "originalQuery", searchResponse.trace().originalQuery(),
                            "rewrittenQuery", searchResponse.trace().rewrittenQuery(),
                            "topFinalScore", retrieved.get(0).score(),
                            "topRerankScore", retrieved.get(0).rerankScore()
                    ))
            );
        }

        Instant completedAt = Instant.now();
        Message assistantMessage = new Message(
                UUID.randomUUID(),
                conversation.id(),
                MessageRole.ASSISTANT,
                finalAnswer,
                Map.of(
                        "runId", runningRun.id().toString(),
                        "messageType", "rag",
                        "knowledgeBaseId", knowledgeBaseId.toString(),
                        "originalQuery", searchResponse.trace().originalQuery(),
                        "rewrittenQuery", searchResponse.trace().rewrittenQuery(),
                        "citations", citationMetadata(citations)
                ),
                completedAt
        );
        Conversation updatedConversation = new Conversation(
                conversation.id(),
                conversation.tenantId(),
                conversation.userId(),
                conversation.title(),
                append(messagesWithUserInput, assistantMessage),
                conversation.modelProviderId(),
                conversation.createdAt(),
                completedAt
        );
        conversationStore.save(updatedConversation);

        AgentRun completedRun = new AgentRun(
                runningRun.id(),
                runningRun.conversationId(),
                runningRun.userId(),
                AgentRunStatus.COMPLETED,
                runningRun.userInput(),
                finalAnswer,
                runningRun.toolCalls(),
                append(runningRun.events(), completionEvents),
                modelResponse == null ? noModelUsage(finalAnswer) : modelResponse.usage(),
                Map.of(
                        "messageType", "rag",
                        "knowledgeBaseId", knowledgeBaseId.toString(),
                        "topK", topK,
                        "originalQuery", searchResponse.trace().originalQuery(),
                        "rewrittenQuery", searchResponse.trace().rewrittenQuery(),
                        "retrievalTrace", traceMetadata(searchResponse.trace()),
                        "citations", citationMetadata(citations)
                ),
                runningRun.createdAt(),
                completedAt,
                completedAt
        );
        agentRunStore.save(completedRun);
        agentMetricsService.recordAgentRun(
                completedRun.status(),
                Duration.between(completedRun.createdAt(), completedRun.completedAt())
        );

        return new RagMessageResult(updatedConversation, userMessage, assistantMessage, completedRun, citations);
    }

    private AgentRun withEvents(AgentRun run, List<RunEvent> events) {
        return new AgentRun(
                run.id(),
                run.conversationId(),
                run.userId(),
                run.status(),
                run.userInput(),
                run.finalAnswer(),
                run.toolCalls(),
                events,
                run.usage(),
                run.context(),
                run.createdAt(),
                Instant.now(),
                run.completedAt()
        );
    }

    private RunEvent runEvent(UUID runId, RunEventType type, String message, Map<String, Object> payload) {
        return new RunEvent(UUID.randomUUID(), runId, type, message, payload, Instant.now());
    }

    private RagCitation toCitation(KnowledgeSearchResult result) {
        return new RagCitation(
                result.chunk().documentId(),
                result.chunk().chunkIndex(),
                result.chunk().sectionTitle(),
                result.score(),
                preview(result.chunk().content())
        );
    }

    private String buildRagPrompt(String query, List<KnowledgeSearchResult> retrieved) {
        StringBuilder builder = new StringBuilder();
        builder.append("Answer the question using only the context below.\n");
        builder.append("If the answer is not supported by the context, say: 无法从知识库确认该问题。\n");
        builder.append("Return a concise answer in Chinese and cite sources by documentId and chunkIndex.\n\n");
        builder.append("Question:\n").append(query).append("\n\n");
        builder.append("Context:\n");
        for (int i = 0; i < retrieved.size(); i++) {
            KnowledgeSearchResult result = retrieved.get(i);
            builder.append("[source ").append(i + 1).append("]\n");
            builder.append("documentId: ").append(result.chunk().documentId()).append("\n");
            builder.append("chunkIndex: ").append(result.chunk().chunkIndex()).append("\n");
            if (result.chunk().sectionTitle() != null && !result.chunk().sectionTitle().isBlank()) {
                builder.append("sectionTitle: ").append(result.chunk().sectionTitle()).append("\n");
            }
            builder.append("score: ").append(String.format(java.util.Locale.ROOT, "%.4f", result.score())).append("\n");
            builder.append("content: ").append(result.chunk().content()).append("\n\n");
        }
        return builder.toString();
    }

    private String appendCitationText(String answer, List<RagCitation> citations) {
        String citationText = citations.stream()
                .map(citation -> citation.documentId() + "#chunk-" + citation.chunkIndex())
                .reduce((left, right) -> left + ", " + right)
                .orElse("");
        return answer + "\n\n引用: " + citationText;
    }

    private List<Map<String, Object>> citationMetadata(List<RagCitation> citations) {
        return citations.stream()
                .map(citation -> Map.<String, Object>of(
                        "documentId", citation.documentId().toString(),
                        "chunkIndex", citation.chunkIndex(),
                        "sectionTitle", citation.sectionTitle() == null ? "" : citation.sectionTitle(),
                        "score", citation.score(),
                        "contentPreview", citation.contentPreview()
                ))
                .toList();
    }

    private Map<String, Object> traceMetadata(KnowledgeSearchTrace trace) {
        return Map.of(
                "rewrittenQueries", trace.rewrittenQueries(),
                "rewriteStrategy", trace.rewriteStrategy(),
                "rewriteReason", trace.rewriteReason(),
                "expandedTerms", trace.expandedTerms(),
                "intents", trace.intents(),
                "matchedRules", trace.matchedRules(),
                "modelRewriteAttempted", trace.modelRewriteAttempted(),
                "recallBeforeRerank", trace.recallBeforeRerank().stream()
                        .map(item -> Map.<String, Object>of(
                                "documentId", item.documentId().toString(),
                                "chunkIndex", item.chunkIndex(),
                                "retrievalScore", item.retrievalScore(),
                                "vectorScore", item.vectorScore(),
                                "keywordOverlap", item.keywordOverlap(),
                                "titleBoost", item.titleBoost(),
                                "metadataBoost", item.metadataBoost(),
                                "rerankScore", item.rerankScore(),
                                "finalScore", item.finalScore()
                        ))
                        .toList(),
                "reranked", trace.reranked().stream()
                        .map(item -> Map.<String, Object>of(
                                "documentId", item.documentId().toString(),
                                "chunkIndex", item.chunkIndex(),
                                "retrievalScore", item.retrievalScore(),
                                "vectorScore", item.vectorScore(),
                                "keywordOverlap", item.keywordOverlap(),
                                "titleBoost", item.titleBoost(),
                                "metadataBoost", item.metadataBoost(),
                                "rerankScore", item.rerankScore(),
                                "finalScore", item.finalScore()
                        ))
                .toList()
        );
    }

    private List<String> recentMessageContents(Conversation conversation) {
        int fromIndex = Math.max(0, conversation.messages().size() - 6);
        return conversation.messages().subList(fromIndex, conversation.messages().size()).stream()
                .map(message -> message.role() + ": " + message.content())
                .toList();
    }

    private String preview(String content) {
        if (content == null) {
            return "";
        }
        String normalized = content.replaceAll("\\s+", " ").trim();
        return normalized.length() <= 180 ? normalized : normalized.substring(0, 180) + "...";
    }

    private ModelUsage noModelUsage(String answer) {
        return new ModelUsage("rag", "no-model", 0, estimateTokens(answer), 0);
    }

    private int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }

    private <T> List<T> append(List<T> current, T item) {
        List<T> next = new ArrayList<>(current);
        next.add(item);
        return List.copyOf(next);
    }

    private <T> List<T> append(List<T> current, List<T> items) {
        List<T> next = new ArrayList<>(current);
        next.addAll(items);
        return List.copyOf(next);
    }
}
