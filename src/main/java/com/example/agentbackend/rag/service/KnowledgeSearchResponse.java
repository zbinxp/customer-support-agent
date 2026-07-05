package com.example.agentbackend.rag.service;

import java.util.List;

public record KnowledgeSearchResponse(
        List<KnowledgeSearchResult> results,
        KnowledgeSearchTrace trace
) {
}
