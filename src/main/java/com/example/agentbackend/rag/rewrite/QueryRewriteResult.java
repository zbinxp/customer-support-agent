package com.example.agentbackend.rag.rewrite;

import java.util.List;

public record QueryRewriteResult(
        String originalQuery,
        String rewrittenQuery,
        List<String> rewrittenQueries,
        String strategy,
        String reason,
        List<String> expandedTerms,
        List<String> intents,
        List<String> matchedRules,
        boolean modelAttempted
) {
    public QueryRewriteResult(
            String originalQuery,
            String rewrittenQuery,
            String strategy,
            String reason,
            List<String> expandedTerms,
            boolean modelAttempted
    ) {
        this(
                originalQuery,
                rewrittenQuery,
                rewrittenQuery == null || rewrittenQuery.isBlank() ? List.of() : List.of(rewrittenQuery),
                strategy,
                reason,
                expandedTerms,
                List.of(),
                List.of(),
                modelAttempted
        );
    }
}
