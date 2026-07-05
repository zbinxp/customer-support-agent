package com.example.agentbackend.rag.service;

import java.util.UUID;

public record KnowledgeSearchTraceItem(
        UUID documentId,
        int chunkIndex,
        double retrievalScore,
        double vectorScore,
        double keywordOverlap,
        double titleBoost,
        double metadataBoost,
        double rerankScore,
        double finalScore
) {
    public KnowledgeSearchTraceItem(
            UUID documentId,
            int chunkIndex,
            double retrievalScore,
            double rerankScore,
            double finalScore
    ) {
        this(documentId, chunkIndex, retrievalScore, 0, 0, 0, 0, rerankScore, finalScore);
    }
}
