package com.example.agentbackend.rag.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record EvalCaseResult(
    UUID id,
    UUID runId,
    UUID caseId,
    String question,
    String goldenAnswer,
    List<Map<String, Object>> retrievedChunks,
    boolean top1Hit,
    boolean topKHit,
    double mrr,
    double ndcg,
    double recallAtK,
    String generatedAnswer,
    Double faithfulnessScore,
    Double answerRelevanceScore,
    String judgeReasoning,
    String errorMessage,
    long latencyMs,
    Instant createdAt
) {}
