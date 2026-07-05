package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.DocumentChunk;

public record DocumentChunkCandidate(
        DocumentChunk chunk,
        double retrievalScore
) {
}
