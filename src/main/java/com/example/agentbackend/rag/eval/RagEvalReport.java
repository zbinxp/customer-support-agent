package com.example.agentbackend.rag.eval;

import java.util.List;
import java.util.UUID;

public record RagEvalReport(
        UUID knowledgeBaseId,
        String tenantId,
        int topK,
        int totalCases,
        int top1Hits,
        int topKHits,
        double top1HitRate,
        double topKHitRate,
        List<RagEvalCaseResult> results,
        List<RagEvalCaseResult> failures
) {
}
