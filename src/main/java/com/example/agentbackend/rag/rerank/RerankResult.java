package com.example.agentbackend.rag.rerank;

import com.example.agentbackend.rag.domain.DocumentChunk;

public record RerankResult(
        DocumentChunk chunk,
        double retrievalScore,
        double vectorScore,
        double keywordOverlap,
        double titleBoost,
        double metadataBoost,
        double rerankScore,
        double finalScore,
        String reason
) {
}
