package com.example.agentbackend.rag.service;

import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.MessageRole;
import com.example.agentbackend.model.ChatModelRequest;
import com.example.agentbackend.model.ModelClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class EvalJudgeService {

    private static final Logger log = LoggerFactory.getLogger(EvalJudgeService.class);
    private static final int MAX_RETRIES = 2;

    private static final String JUDGE_PROMPT = """
            You are an expert RAG evaluator. Score the generated answer.

            ## Query
            %s

            ## Retrieved Context
            %s

            ## Golden Answer (ground truth)
            %s

            ## Generated Answer
            %s

            Respond in JSON:
            {
              "faithfulness_score": 1-5,
              "faithfulness_reasoning": "...",
              "answer_relevance_score": 1-5,
              "relevance_reasoning": "...",
              "overall_score": 1-5
            }
            """;

    private final ModelClient modelClient;
    private final ObjectMapper objectMapper;

    public EvalJudgeService(ModelClient modelClient, ObjectMapper objectMapper) {
        this.modelClient = modelClient;
        this.objectMapper = objectMapper;
    }

    public JudgeResult evaluate(String question, String goldenAnswer, String retrievedChunks, String generatedAnswer) {
        String context = retrievedChunks == null || retrievedChunks.isBlank() ? "No retrieved context." : retrievedChunks;
        String golden = goldenAnswer == null || goldenAnswer.isBlank() ? "Not provided." : goldenAnswer;
        String prompt = JUDGE_PROMPT.formatted(question, context, golden, generatedAnswer);

        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                var response = modelClient.chat(new ChatModelRequest(
                        null,
                        List.of(new Message(null, null, MessageRole.USER, prompt, Map.of(), null))
                ));
                String json = extractJson(response.content());
                Map<String, Object> parsed = objectMapper.readValue(json, Map.class);

                Number faithfulnessScore = (Number) parsed.get("faithfulness_score");
                Number relevanceScore = (Number) parsed.get("answer_relevance_score");
                String faithReasoning = (String) parsed.get("faithfulness_reasoning");
                String relevReasoning = (String) parsed.get("relevance_reasoning");

                if (faithfulnessScore != null || relevanceScore != null) {
                    return new JudgeResult(
                            faithfulnessScore != null ? faithfulnessScore.doubleValue() : null,
                            relevanceScore != null ? relevanceScore.doubleValue() : null,
                            faithReasoning,
                            relevReasoning
                    );
                }
            } catch (Exception e) {
                log.warn("Judge attempt {}/{} failed: {}", attempt + 1, MAX_RETRIES + 1, e.getMessage());
            }
        }
        return new JudgeResult(null, null, "Judge failed after " + (MAX_RETRIES + 1) + " attempts", null);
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

    public record JudgeResult(
            Double faithfulnessScore,
            Double answerRelevanceScore,
            String faithfulnessReasoning,
            String relevanceReasoning
    ) {}
}
