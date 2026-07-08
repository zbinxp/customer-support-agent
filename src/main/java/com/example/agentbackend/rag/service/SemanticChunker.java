package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.model.EmbeddingModelClient;
import com.example.agentbackend.rag.model.EmbeddingResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Component
public class SemanticChunker {

    private static final Logger log = LoggerFactory.getLogger(SemanticChunker.class);

    private final SemanticChunkerConfig config;
    private EmbeddingModelClient embeddingClient;

    /** For tests: override the injected client. */
    void setEmbeddingClient(EmbeddingModelClient client) {
        this.embeddingClient = client;
    }

    public SemanticChunker(SemanticChunkerConfig config, EmbeddingModelClient embeddingClient) {
        this.config = config;
        this.embeddingClient = embeddingClient;
    }

    /**
     * Chunk an entire document, splitting on Markdown headings first.
     * Returns ChunkDrafts compatible with the existing DocumentChunker.ChunkDraft record.
     */
    public List<DocumentChunker.ChunkDraft> chunk(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        List<Section> sections = parseSections(content);
        List<DocumentChunker.ChunkDraft> allChunks = new ArrayList<>();
        for (Section section : sections) {
            List<DocumentChunker.ChunkDraft> sectionChunks = chunkSection(section.title(), section.content());
            allChunks.addAll(sectionChunks);
        }
        return mergeSmallChunks(allChunks);
    }

    // Package-visible for testing
    List<DocumentChunker.ChunkDraft> chunkSection(String sectionTitle, String sectionContent) {
        if (sectionContent == null || sectionContent.isBlank()) {
            return List.of();
        }

        // 1. Segment the section
        List<Segment> segments = segmentSection(sectionContent);
        if (segments.isEmpty()) {
            return List.of();
        }

        // 2. Produce drafts via fast path, embedding path, or fallback
        List<DocumentChunker.ChunkDraft> drafts;
        if (segments.size() <= 3) {
            // Fast path: ≤3 segments → merge all into one chunk, no embedding needed
            drafts = buildChunksFromSegments(sectionTitle, segments);
        } else {
            // 3. Embed segments in batch (with one retry on failure)
            List<String> texts = segments.stream().map(Segment::text).toList();
            List<Double> similarities;
            try {
                var responses = embeddingClient.embedBatch(texts);
                similarities = computePairwiseSimilarities(responses);
            } catch (Exception first) {
                try {
                    log.warn("First embedding attempt failed for section '{}', retrying...",
                            sectionTitle != null ? sectionTitle : "(untitled)");
                    var responses = embeddingClient.embedBatch(texts);
                    similarities = computePairwiseSimilarities(responses);
                } catch (Exception second) {
                    log.warn("Embedding failed after retry for section '{}', falling back to fixed-size: {}",
                            sectionTitle != null ? sectionTitle : "(untitled)", second.getMessage());
                    DocumentChunker fallbackChunker = new DocumentChunker();
                    drafts = fallbackChunker.chunk(sectionContent,
                            charsForTokenBudget(config.getMaxChunkSize()),
                            Math.max(1, charsForTokenBudget(config.getMaxChunkSize() / 6)));
                    return mergeSmallChunks(drafts);
                }
            }
            // 4. Apply merge/split rules
            drafts = applyRules(sectionTitle, segments, similarities);
        }

        // 5. Merge adjacent small chunks (catches trailing orphans the rules can't see)
        return mergeSmallChunks(drafts);
    }

    // ===== Segmenting =====

    List<Segment> segmentSection(String content) {
        String text = content.trim();
        if (text.isBlank()) return List.of();

        List<Segment> segments = new ArrayList<>();
        // Step 1: Extract code blocks FIRST, before any splitting.
        // They are preserved as indivisible segments even if they contain blank lines.
        java.util.regex.Matcher codeMatcher = Pattern.compile("```.*?```", Pattern.DOTALL).matcher(text);
        int lastEnd = 0;
        while (codeMatcher.find()) {
            String before = text.substring(lastEnd, codeMatcher.start()).trim();
            if (!before.isBlank()) {
                segments.addAll(splitParagraphs(before, config.getMaxChunkSize()));
            }
            segments.add(new Segment(codeMatcher.group(), true));
            lastEnd = codeMatcher.end();
        }
        String after = text.substring(lastEnd).trim();
        if (!after.isBlank()) {
            segments.addAll(splitParagraphs(after, config.getMaxChunkSize()));
        }
        return segments;
    }

    private static List<Segment> splitParagraphs(String text, int maxChunkSize) {
        List<Segment> segments = new ArrayList<>();
        String[] parts = text.split("\\n\\n+");
        for (String part : parts) {
            part = part.trim();
            if (part.isBlank()) continue;
            if (isTable(part)) {
                segments.add(new Segment(part, true));
            } else if (estimateTokens(part) > maxChunkSize) {
                for (String sentence : splitSentences(part)) {
                    sentence = sentence.trim();
                    if (!sentence.isBlank()) {
                        segments.add(new Segment(sentence, false));
                    }
                }
            } else {
                segments.add(new Segment(part, false));
            }
        }
        return segments;
    }

    private static boolean isTable(String text) {
        String[] lines = text.split("\\R");
        int pipeLines = 0;
        for (String line : lines) {
            if (line.trim().startsWith("|")) pipeLines++;
        }
        return pipeLines >= 2;
    }

    private static List<String> splitSentences(String text) {
        List<String> sentences = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            current.append(c);
            if ((c == '.' || c == '!' || c == '?')
                    && (i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1)))) {
                sentences.add(current.toString().trim());
                current = new StringBuilder();
            }
        }
        if (!current.isEmpty()) {
            sentences.add(current.toString().trim());
        }
        return sentences;
    }

    // ===== Embedding =====

    private List<Double> computePairwiseSimilarities(List<EmbeddingResponse> responses) {
        List<Double> similarities = new ArrayList<>();
        for (int i = 0; i < responses.size() - 1; i++) {
            double sim = cosineSimilarity(responses.get(i).vector(), responses.get(i + 1).vector());
            similarities.add(sim);
        }
        return similarities;
    }

    static double cosineSimilarity(List<Double> a, List<Double> b) {
        if (a == null || b == null || a.size() != b.size() || a.isEmpty()) {
            return 0.0;
        }
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.size(); i++) {
            dot += a.get(i) * b.get(i);
            normA += a.get(i) * a.get(i);
            normB += b.get(i) * b.get(i);
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom == 0 ? 0 : dot / denom;
    }

    // ===== Rule application =====

    private List<DocumentChunker.ChunkDraft> applyRules(
            String sectionTitle,
            List<Segment> segments,
            List<Double> similarities
    ) {
        List<DocumentChunker.ChunkDraft> chunks = new ArrayList<>();
        StringBuilder currentChunk = new StringBuilder();
        int minTokens = config.getMinChunkSize();
        int maxTokens = config.getMaxChunkSize();
        double threshold = config.getSimilarityThreshold();

        for (int i = 0; i < segments.size(); i++) {
            String segText = segments.get(i).text();
            int currentTokens = estimateTokens(currentChunk.toString());
            int mergedTokens = estimateTokens(mergedText(currentChunk.toString(), segText));

            if (currentChunk.isEmpty()) {
                currentChunk.append(segText);
                continue;
            }

            // Rule 1: Hard cap — adding this segment would exceed max, so emit current chunk first
            if (mergedTokens > maxTokens) {
                chunks.add(new DocumentChunker.ChunkDraft(sectionTitle, currentChunk.toString().trim(), estimateTokens(currentChunk.toString())));
                currentChunk = new StringBuilder(segText);
                continue;
            }

            // Rule 2: Minimum merge — current chunk too small, merge if it fits within maxSize
            if (currentTokens < minTokens) {
                if (mergedTokens <= maxTokens) {
                    currentChunk.append("\n\n").append(segText);
                } else {
                    chunks.add(new DocumentChunker.ChunkDraft(sectionTitle, currentChunk.toString().trim(), estimateTokens(currentChunk.toString())));
                    currentChunk = new StringBuilder(segText);
                }
                continue;
            }

            // Rule 3: Semantic split (if similarity available and below threshold)
            double sim = (i - 1 < similarities.size()) ? similarities.get(i - 1) : threshold;
            if (sim < threshold) {
                chunks.add(new DocumentChunker.ChunkDraft(sectionTitle, currentChunk.toString().trim(), estimateTokens(currentChunk.toString())));
                currentChunk = new StringBuilder(segText);
                continue;
            }

            // Rule 4: Merge
            currentChunk.append("\n\n").append(segText);
        }

        // Emit the last chunk (mergeSmallChunks will handle minSize violations later)
        if (!currentChunk.isEmpty()) {
            chunks.add(new DocumentChunker.ChunkDraft(sectionTitle, currentChunk.toString().trim(), estimateTokens(currentChunk.toString())));
        }

        return chunks;
    }

    private List<DocumentChunker.ChunkDraft> buildChunksFromSegments(String sectionTitle, List<Segment> segments) {
        List<DocumentChunker.ChunkDraft> drafts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < segments.size(); i++) {
            if (!current.isEmpty()) {
                current.append("\n\n");
            }
            current.append(segments.get(i).text());
        }
        if (!current.isEmpty()) {
            String text = current.toString().trim();
            drafts.add(new DocumentChunker.ChunkDraft(sectionTitle, text, estimateTokens(text)));
        }
        return drafts;
    }

    private List<Section> parseSections(String content) {
        List<Section> sections = new ArrayList<>();
        String currentTitle = null;
        StringBuilder currentContent = new StringBuilder();
        for (String line : content.split("\\R")) {
            if (line.matches("^#{1,6}\\s+.+")) {
                addSection(sections, currentTitle, currentContent);
                currentTitle = line.replaceFirst("^#{1,6}\\s+", "").trim();
                currentContent = new StringBuilder();
            } else {
                currentContent.append(line).append('\n');
            }
        }
        addSection(sections, currentTitle, currentContent);
        if (sections.isEmpty()) {
            sections.add(new Section(null, content));
        }
        return sections;
    }

    private void addSection(List<Section> sections, String title, StringBuilder content) {
        String text = content.toString().trim();
        if (!text.isBlank()) {
            sections.add(new Section(title, text));
        }
    }

    private static int estimateTokens(String text) {
        return DocumentChunker.estimateTokens(text);
    }

    /**
     * Post-processing: merge adjacent chunks where either is below minChunkSize tokens,
     * as long as the merged result stays within maxChunkSize tokens. Catches edge cases
     * (trailing orphans, fixed-fallback splits) that the forward rules can't see.
     * A single orphan that can't fit next to either neighbor may still survive.
     */
    private List<DocumentChunker.ChunkDraft> mergeSmallChunks(List<DocumentChunker.ChunkDraft> drafts) {
        if (drafts.size() <= 1) return drafts;

        List<DocumentChunker.ChunkDraft> result = new ArrayList<>();
        result.add(drafts.get(0));

        for (int i = 1; i < drafts.size(); i++) {
            DocumentChunker.ChunkDraft current = drafts.get(i);
            DocumentChunker.ChunkDraft previous = result.get(result.size() - 1);

            int currentTokens = current.tokenCount();
            int previousTokens = previous.tokenCount();
            String merged = previous.content() + "\n\n" + current.content();
            int mergedTokens = estimateTokens(merged);

            // If either chunk is below minSize and merging won't exceed maxSize, merge
            boolean eitherTooSmall = currentTokens < config.getMinChunkSize() || previousTokens < config.getMinChunkSize();
            if (eitherTooSmall && mergedTokens <= config.getMaxChunkSize()) {
                result.remove(result.size() - 1);
                result.add(new DocumentChunker.ChunkDraft(previous.sectionTitle(), merged, mergedTokens));
            } else {
                result.add(current);
            }
        }
        return result;
    }

    private static String mergedText(String current, String next) {
        if (current == null || current.isBlank()) {
            return next;
        }
        return current + "\n\n" + next;
    }

    private static int charsForTokenBudget(int tokenBudget) {
        return Math.max(1, tokenBudget * 4);
    }

    // ===== Internal records =====

    record Section(String title, String content) {
    }

    record Segment(String text, boolean isAtomic) {
    }
}
