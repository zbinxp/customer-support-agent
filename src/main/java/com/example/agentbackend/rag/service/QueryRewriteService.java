package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.rewrite.QueryRewriteClient;
import com.example.agentbackend.rag.rewrite.QueryRewriteRequest;
import com.example.agentbackend.rag.rewrite.QueryRewriteResult;
import com.example.agentbackend.rag.rewrite.RagRewriteProperties;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

@Service
public class QueryRewriteService {

    private final QueryRewriteClient queryRewriteClient;
    private final RagRewriteProperties properties;

    public QueryRewriteService(QueryRewriteClient queryRewriteClient, RagRewriteProperties properties) {
        this.queryRewriteClient = queryRewriteClient;
        this.properties = properties;
    }

    public String rewrite(String query) {
        return rewrite(new QueryRewriteRequest(null, null, null, query, List.of())).rewrittenQuery();
    }

    public QueryRewriteResult rewrite(QueryRewriteRequest request) {
        QueryRewriteResult modelResult = queryRewriteClient.rewrite(request);
        if (isUsable(modelResult)) {
            return modelResult;
        }

        QueryRewriteResult ruleResult = rewriteWithRules(request);
        return new QueryRewriteResult(
                ruleResult.originalQuery(),
                ruleResult.rewrittenQuery(),
                ruleResult.rewrittenQueries(),
                modelResult.modelAttempted() ? "model_with_rule_fallback" : "rule_fallback",
                modelResult.reason() + "; fallback=" + ruleResult.reason(),
                ruleResult.expandedTerms(),
                ruleResult.intents(),
                ruleResult.matchedRules(),
                modelResult.modelAttempted()
        );
    }

    private QueryRewriteResult rewriteWithRules(QueryRewriteRequest request) {
        String query = request.originalQuery();
        if (query == null) {
            return new QueryRewriteResult("", "", List.of(), "rule", "blank_query", List.of(), List.of(), List.of(), false);
        }
        String normalized = query.trim().replaceAll("\\s+", " ");
        String lower = normalized.toLowerCase(Locale.ROOT);
        LinkedHashSet<String> expandedTerms = new LinkedHashSet<>();
        LinkedHashSet<String> intents = new LinkedHashSet<>();
        LinkedHashSet<String> matchedRules = new LinkedHashSet<>();

        for (RagRewriteProperties.RewriteRule rule : properties.getRules()) {
            if (!ruleApplies(rule, request)) {
                continue;
            }
            boolean matched = rule.getTriggers().stream()
                    .filter(trigger -> trigger != null && !trigger.isBlank())
                    .map(trigger -> trigger.toLowerCase(Locale.ROOT))
                    .anyMatch(lower::contains);
            if (!matched) {
                continue;
            }
            if (rule.getId() != null && !rule.getId().isBlank()) {
                matchedRules.add(rule.getId());
            }
            if (rule.getIntent() != null && !rule.getIntent().isBlank()) {
                intents.add(rule.getIntent());
            }
            rule.getExpansions().stream()
                    .filter(expansion -> expansion != null && !expansion.isBlank())
                    .forEach(expandedTerms::add);
        }

        List<String> rewrittenQueries = buildRewrittenQueries(normalized, expandedTerms);
        String reason = matchedRules.isEmpty() ? "normalized_only" : "matched_configured_rules";
        return new QueryRewriteResult(
                normalized,
                rewrittenQueries.get(0),
                rewrittenQueries,
                "rule",
                reason,
                List.copyOf(expandedTerms),
                List.copyOf(intents),
                List.copyOf(matchedRules),
                false
        );
    }

    private boolean ruleApplies(RagRewriteProperties.RewriteRule rule, QueryRewriteRequest request) {
        if (!rule.getTenantIds().isEmpty() && !rule.getTenantIds().contains(request.tenantId())) {
            return false;
        }
        if (!rule.getKnowledgeBaseIds().isEmpty()) {
            String knowledgeBaseId = request.knowledgeBaseId() == null ? "" : request.knowledgeBaseId().toString();
            return rule.getKnowledgeBaseIds().contains(knowledgeBaseId);
        }
        return true;
    }

    private List<String> buildRewrittenQueries(String normalized, LinkedHashSet<String> expandedTerms) {
        StringBuilder combined = new StringBuilder(normalized);
        for (String expandedTerm : expandedTerms) {
            String lowerCombined = combined.toString().toLowerCase(Locale.ROOT);
            if (!lowerCombined.contains(expandedTerm.toLowerCase(Locale.ROOT))) {
                combined.append(' ').append(expandedTerm);
            }
        }

        LinkedHashSet<String> queries = new LinkedHashSet<>();
        queries.add(combined.toString());
        queries.add(normalized);
        for (String expandedTerm : expandedTerms) {
            queries.add(normalized + " " + expandedTerm);
        }
        int maxQueries = Math.max(1, properties.getMaxQueries());
        return queries.stream()
                .filter(query -> query != null && !query.isBlank())
                .limit(maxQueries)
                .toList();
    }

    private boolean isUsable(QueryRewriteResult result) {
        if (result == null || result.rewrittenQuery() == null || result.rewrittenQuery().isBlank()) {
            return false;
        }
        String original = result.originalQuery() == null ? "" : result.originalQuery().trim();
        String rewritten = result.rewrittenQuery().trim();
        if (rewritten.length() < Math.max(2, original.length() / 2)) {
            return false;
        }
        return !rewritten.toLowerCase(Locale.ROOT).startsWith("stub assistant reply");
    }
}
