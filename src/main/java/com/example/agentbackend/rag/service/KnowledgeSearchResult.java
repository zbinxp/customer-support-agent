package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentChunk;

public record KnowledgeSearchResult(
        DocumentChunk chunk,
        double score,
        double retrievalScore,
        double rerankScore,
        String assembledContent
) {
    public KnowledgeSearchResult(DocumentChunk chunk, double score) {
        this(chunk, score, score, score, null);
    }

    public KnowledgeSearchResult(DocumentChunk chunk, double score, double retrievalScore, double rerankScore) {
        this(chunk, score, retrievalScore, rerankScore, null);
    }
}
