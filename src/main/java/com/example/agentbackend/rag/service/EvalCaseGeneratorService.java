package com.example.agentbackend.rag.service;

import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.MessageRole;
import com.example.agentbackend.model.ChatModelRequest;
import com.example.agentbackend.model.ModelClient;
import com.example.agentbackend.rag.domain.DocumentChunk;
import com.example.agentbackend.rag.domain.EvalCase;
import com.example.agentbackend.rag.store.DocumentChunkStore;
import com.example.agentbackend.rag.store.EvalCaseStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;

@Service
public class EvalCaseGeneratorService {

    private static final Logger log = LoggerFactory.getLogger(EvalCaseGeneratorService.class);
    private static final String SYSTEM_PROMPT = "You are a QA engineer generating test cases for a RAG system. Generate realistic questions and answers based on document chunks.";
    private static final String USER_PROMPT = """
            Given the following document chunk, generate a realistic user question
            that would be answered by this content. Also generate the expected answer.

            Chunk: %s
            Section: %s

            Respond ONLY with valid JSON:
            {"question": "...", "goldenAnswer": "..."}
            """;

    private final DocumentChunkStore chunkStore;
    private final EvalCaseStore caseStore;
    private final ModelClient modelClient;
    private final ObjectMapper objectMapper;

    public EvalCaseGeneratorService(
            DocumentChunkStore chunkStore,
            EvalCaseStore caseStore,
            ModelClient modelClient,
            ObjectMapper objectMapper
    ) {
        this.chunkStore = chunkStore;
        this.caseStore = caseStore;
        this.modelClient = modelClient;
        this.objectMapper = objectMapper;
    }

    public int generateCases(UUID datasetId, UUID knowledgeBaseId,
                              List<UUID> documentIds, int countPerDocument,
                              boolean generateAnswers) {
        List<EvalCase> generated = new ArrayList<>();
        Instant now = Instant.now();

        for (UUID docId : documentIds) {
            List<DocumentChunk> chunks = chunkStore.findByDocumentId(docId);
            if (chunks.isEmpty()) {
                continue;
            }
            List<DocumentChunk> sampled;
            if (chunks.size() <= countPerDocument) {
                sampled = chunks;
            } else {
                RandomGenerator rng = RandomGenerator.getDefault();
                sampled = rng.ints(0, chunks.size())
                        .distinct()
                        .limit(countPerDocument)
                        .mapToObj(chunks::get)
                        .toList();
            }

            for (DocumentChunk chunk : sampled) {
                try {
                    String content = chunk.content();
                    if (content == null) continue;
                    String truncated = content.length() > 2000 ? content.substring(0, 2000) : content;
                    String section = chunk.sectionTitle() == null ? "" : chunk.sectionTitle();

                    var response = modelClient.chat(new ChatModelRequest(
                            null,
                            List.of(
                                    new Message(null, null, MessageRole.SYSTEM, SYSTEM_PROMPT, Map.of(), null),
                                    new Message(null, null, MessageRole.USER, USER_PROMPT.formatted(truncated, section), Map.of(), null)
                            )
                    ));

                    String json = extractJson(response.content());
                    Map<String, Object> parsed = objectMapper.readValue(json, Map.class);

                    String question = (String) parsed.get("question");
                    String goldenAnswer = generateAnswers ? (String) parsed.get("goldenAnswer") : null;
                    if (question == null || question.isBlank()) continue;

                    generated.add(new EvalCase(
                            UUID.randomUUID(), datasetId, question,
                            docId, chunk.chunkIndex(), goldenAnswer, now, now
                    ));
                } catch (Exception e) {
                    log.warn("Failed to generate case for chunk {}: {}", chunk.id(), e.getMessage());
                }
            }
        }

        if (!generated.isEmpty()) {
            caseStore.saveAll(generated);
        }
        return generated.size();
    }

    private String extractJson(String text) {
        if (text == null) return "{}";
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return "{}";
    }
}
