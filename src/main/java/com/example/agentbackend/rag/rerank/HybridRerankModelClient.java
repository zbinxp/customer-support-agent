package com.example.agentbackend.rag.rerank;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(HybridRerankModelClient.class);
    private static final Pattern SPLIT_PATTERN = Pattern.compile("[^\\p{IsAlphabetic}\\p{IsDigit}]+");
    private static final double VECTOR_WEIGHT = 0.55;
    private static final double KEYWORD_WEIGHT = 0.25;
    private static final double TITLE_WEIGHT = 0.10;
    private static final double METADATA_WEIGHT = 0.10;

    @Override
    public List<RerankResult> rerank(RerankRequest request) {
        // Merge terms from both the original and rewritten query.
        // The rewritten query may lose Chinese text (e.g. model translates to
        // English for vector search), so we keep the original to maintain
        // keyword overlap with Chinese document content.
        Set<String> queryTerms = new LinkedHashSet<>();
        Set<String> origTerms = terms(request.originalQuery());
        Set<String> rewriteTerms = terms(request.rewrittenQuery());
        queryTerms.addAll(origTerms);
        queryTerms.addAll(rewriteTerms);

        log.debug("rerank orig=\"{}\" rewritten=\"{}\" origTerms={} rewriteTerms={} mergedTerms={}",
                request.originalQuery(),
                request.rewrittenQuery(),
                origTerms,
                rewriteTerms,
                queryTerms);

        List<RerankResult> results = request.candidates().stream()
                .map(candidate -> toResult(candidate, queryTerms))
                .sorted(Comparator.comparingDouble(RerankResult::finalScore).reversed())
                .toList();

        for (int i = 0; i < results.size(); i++) {
            RerankResult r = results.get(i);
            log.debug("rerank_result rank={} sectionTitle=\"{}\" contentLen={} keyword={} title={} meta={} rerank={} final={}",
                    i + 1,
                    r.chunk().sectionTitle(),
                    r.chunk().content() == null ? 0 : r.chunk().content().length(),
                    r.keywordOverlap(),
                    r.titleBoost(),
                    r.metadataBoost(),
                    r.rerankScore(),
                    r.finalScore());
        }
        return results;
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

    /**
     * Extracts keyword terms from text for overlap scoring.
     *
     * For CJK text, character bigrams are generated since the default
     * regex-based tokenization (which splits on non-alphabetic characters)
     * cannot segment Chinese/Japanese/Korean text into meaningful words.
     * Character bigrams provide a lightweight, dependency-free approximation
     * of word-level matching for CJK content.
     *
     * For non-CJK text, the original regex-based splitting is used.
     */
    private Set<String> terms(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        Set<String> terms = new LinkedHashSet<>();
        String lower = value.toLowerCase(Locale.ROOT);
        for (String token : SPLIT_PATTERN.split(lower)) {
            if (token.length() < 2) {
                continue;
            }
            if (containsCjk(token)) {
                // CJK text cannot be segmented by regex; use character bigrams instead
                for (int i = 0; i < token.length() - 1; i++) {
                    terms.add(token.substring(i, i + 2));
                }
            } else {
                terms.add(token);
            }
        }
        return terms;
    }

    /**
     * Checks whether the given string contains any CJK (Chinese/Japanese/Korean) characters.
     */
    private static boolean containsCjk(String text) {
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            if (isCjkCodePoint(codePoint)) {
                return true;
            }
            i += Character.charCount(codePoint);
        }
        return false;
    }

    /**
     * Returns true if the Unicode code point belongs to CJK Unified Ideographs,
     * CJK Unified Ideographs Extension A/B, or CJK Compatibility Ideographs blocks.
     */
    private static boolean isCjkCodePoint(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF)      // CJK Unified Ideographs
                || (cp >= 0x3400 && cp <= 0x4DBF)   // CJK Unified Ideographs Extension A
                || (cp >= 0x20000 && cp <= 0x2A6DF) // CJK Unified Ideographs Extension B
                || (cp >= 0xF900 && cp <= 0xFAFF);  // CJK Compatibility Ideographs
    }
}
