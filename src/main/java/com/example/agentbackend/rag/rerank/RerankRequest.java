package com.example.agentbackend.rag.rerank;

import java.util.List;

public record RerankRequest(
        String originalQuery,
        String rewrittenQuery,
        List<RerankCandidate> candidates
) {
}
