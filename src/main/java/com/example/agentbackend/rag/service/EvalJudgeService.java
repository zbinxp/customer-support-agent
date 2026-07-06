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
    private static final String FAITHFULNESS_PROMPT = """
            You are an expert RAG evaluator. Score how well the generated answer
            is grounded in the retrieved context.

            ## Query
            %s

            ## Retrieved Context (chunks)
            %s

            ## Generated Answer
            %s

            Rate 1-5:
            1 = Major hallucination — claims not supported by any retrieved chunk
            2 = Partial hallucination — some claims unsupported
            3 = Mostly grounded — minor unsupported details
            4 = Well grounded — all claims supported
            5 = Fully grounded — answer uses only and exactly the retrieved context

            Respond ONLY with valid JSON:
            {"score": 4, "reasoning": "..."}
            """;

    private static final String RELEVANCE_PROMPT = """
            You are an expert RAG evaluator. Score how well the generated answer
            addresses the user's question.

            ## Query
            %s

            ## Generated Answer
            %s

            Rate 1-5:
            1 = Completely irrelevant
            2 = Tangentially related
            3 = Partially answers the query
            4 = Mostly addresses the query
            5 = Fully and precisely answers the query

            Respond ONLY with valid JSON:
            {"score": 4, "reasoning": "..."}
            """;

    private final ModelClient modelClient;
    private final ObjectMapper objectMapper;

    public EvalJudgeService(ModelClient modelClient, ObjectMapper objectMapper) {
        this.modelClient = modelClient;
        this.objectMapper = objectMapper;
    }

    public JudgeResult evaluateFaithfulness(String question, String retrievedChunks, String generatedAnswer) {
        String prompt = FAITHFULNESS_PROMPT.formatted(question, retrievedChunks, generatedAnswer);
        return callJudge(prompt);
    }

    public JudgeResult evaluateRelevance(String question, String generatedAnswer) {
        String prompt = RELEVANCE_PROMPT.formatted(question, generatedAnswer);
        return callJudge(prompt);
    }

    private JudgeResult callJudge(String prompt) {
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                var response = modelClient.chat(new ChatModelRequest(
                        null,
                        List.of(
                                new Message(null, null, MessageRole.USER, prompt, Map.of(), null)
                        )
                ));
                String json = extractJson(response.content());
                Map<String, Object> parsed = objectMapper.readValue(json, Map.class);
                Number scoreNum = (Number) parsed.get("score");
                String reasoning = (String) parsed.get("reasoning");
                if (scoreNum != null) {
                    return new JudgeResult(scoreNum.doubleValue(), reasoning);
                }
            } catch (Exception e) {
                log.warn("Judge attempt {}/{} failed: {}", attempt + 1, MAX_RETRIES + 1, e.getMessage());
            }
        }
        throw new RuntimeException("LLM Judge failed after " + (MAX_RETRIES + 1) + " attempts");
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

    public record JudgeResult(double score, String reasoning) {}
}
