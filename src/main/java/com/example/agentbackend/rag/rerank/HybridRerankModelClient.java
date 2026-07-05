package com.example.agentbackend.rag.rerank;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class HybridRerankModelClient implements RerankModelClient {

    private static final Pattern SPLIT_PATTERN = Pattern.compile("[^\\p{IsAlphabetic}\\p{IsDigit}]+");
    private static final double VECTOR_WEIGHT = 0.55;
    private static final double KEYWORD_WEIGHT = 0.25;
    private static final double TITLE_WEIGHT = 0.10;
    private static final double METADATA_WEIGHT = 0.10;

    @Override
    public List<RerankResult> rerank(RerankRequest request) {
        Set<String> queryTerms = terms(request.rewrittenQuery());
        return request.candidates().stream()
                .map(candidate -> toResult(candidate, queryTerms))
                .sorted(Comparator.comparingDouble(RerankResult::finalScore).reversed())
                .toList();
    }

    private RerankResult toResult(RerankCandidate candidate, Set<String> queryTerms) {
        double vectorScore = normalizeCosine(candidate.retrievalScore());
        double keywordOverlap = overlapScore(queryTerms, terms(candidate.chunk().content()));
        double titleBoost = overlapScore(queryTerms, terms(candidate.chunk().sectionTitle()));
        double metadataBoost = metadataBoost(candidate.chunk().metadata());
        double rerankScore = (keywordOverlap * 0.60) + (titleBoost * 0.25) + (metadataBoost * 0.15);
        double finalScore = (vectorScore * VECTOR_WEIGHT)
                + (keywordOverlap * KEYWORD_WEIGHT)
                + (titleBoost * TITLE_WEIGHT)
                + (metadataBoost * METADATA_WEIGHT);
        return new RerankResult(
                candidate.chunk(),
                candidate.retrievalScore(),
                vectorScore,
                keywordOverlap,
                titleBoost,
                metadataBoost,
                rerankScore,
                finalScore,
                "hybrid(vector=0.55,keyword=0.25,title=0.10,metadata=0.10)"
        );
    }

    private double overlapScore(Set<String> queryTerms, Set<String> chunkTerms) {
        if (queryTerms.isEmpty() || chunkTerms.isEmpty()) {
            return 0;
        }
        long matches = queryTerms.stream()
                .filter(chunkTerms::contains)
                .count();
        return matches / (double) queryTerms.size();
    }

    private double normalizeCosine(double cosineScore) {
        return clamp((cosineScore + 1.0) / 2.0);
    }

    private double metadataBoost(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return 0;
        }
        double boost = 0;
        boost = Math.max(boost, numericBoost(metadata.get("boost")));
        boost = Math.max(boost, priorityBoost(metadata.get("priority")));
        boost = Math.max(boost, booleanBoost(metadata.get("trusted")));
        boost = Math.max(boost, sourceTypeBoost(metadata.get("sourceType")));
        if (metadata.get("owner") != null && !metadata.get("owner").toString().isBlank()) {
            boost = Math.max(boost, 0.2);
        }
        return clamp(boost);
    }

    private double numericBoost(Object value) {
        if (value instanceof Number number) {
            return clamp(number.doubleValue());
        }
        return 0;
    }

    private double priorityBoost(Object value) {
        if (value instanceof Number number) {
            return clamp(number.doubleValue() / 10.0);
        }
        return 0;
    }

    private double booleanBoost(Object value) {
        if (value instanceof Boolean bool && bool) {
            return 1.0;
        }
        return 0;
    }

    private double sourceTypeBoost(Object value) {
        if (value == null) {
            return 0;
        }
        String sourceType = value.toString().toUpperCase(Locale.ROOT);
        return switch (sourceType) {
            case "MARKDOWN" -> 0.3;
            case "TEXT" -> 0.2;
            default -> 0;
        };
    }

    private double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private Set<String> terms(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        Set<String> terms = new LinkedHashSet<>();
        for (String token : SPLIT_PATTERN.split(value.toLowerCase(Locale.ROOT))) {
            if (token.length() >= 2) {
                terms.add(token);
            }
        }
        return terms;
    }
}
