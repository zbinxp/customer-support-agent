package com.example.agentbackend.rag.service;

import java.util.List;

public record KnowledgeSearchTrace(
        String originalQuery,
        String rewrittenQuery,
        List<String> rewrittenQueries,
        String rewriteStrategy,
        String rewriteReason,
        List<String> expandedTerms,
        List<String> intents,
        List<String> matchedRules,
        boolean modelRewriteAttempted,
        List<KnowledgeSearchTraceItem> recallBeforeRerank,
        List<KnowledgeSearchTraceItem> reranked
) {
}
