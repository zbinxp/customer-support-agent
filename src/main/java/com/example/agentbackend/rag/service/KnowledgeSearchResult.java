package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentChunk;

public record KnowledgeSearchResult(
        DocumentChunk chunk,
        double score,
        double retrievalScore,
        double rerankScore
) {
    public KnowledgeSearchResult(DocumentChunk chunk, double score) {
        this(chunk, score, score, score);
    }
}
