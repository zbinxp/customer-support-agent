package com.example.agentbackend.rag.rerank;

import com.example.agentbackend.rag.domain.DocumentChunk;

public record RerankCandidate(
        DocumentChunk chunk,
        double retrievalScore
) {
}
