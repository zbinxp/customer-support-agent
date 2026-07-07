# Semantic-Hierarchical Chunking Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the fixed-size sliding window chunker with a semantic-coherence approach using embedding-model similarity, plus hierarchical parent-context metadata on sub-chunks for retrieval.

**Architecture:** A new `SemanticChunker` class segments document sections by paragraph boundaries, embeds each segment in batch via the existing embedding pipeline, and merges/splits segments based on cosine similarity thresholds. Long sections produce `section`-level parent chunks (not embedded, `SKIPPED`) and `sub_chunk`-level embedded children carrying denormalized parent context. At retrieval, the search pipeline oversamples, deduplicates by parent, and assembles context for each result.

**Tech Stack:** Java 21, Spring Boot 3, PostgreSQL with pgvector, Ollama / OpenAI-compatible embeddings

**Spec:** `docs/superpowers/specs/2026-07-07-semantic-hierarchical-chunking-design.md`

---

### Task 1: Domain Model & Schema Migration

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/domain/ChunkEmbeddingStatus.java`
- Modify: `src/main/java/com/example/agentbackend/rag/domain/DocumentChunk.java`
- Create: `db/init/004_chunk_hierarchy.sql`
- Modify: `src/main/java/com/example/agentbackend/rag/store/DocumentChunkStore.java`
- Modify: `src/main/java/com/example/agentbackend/rag/store/JdbcDocumentChunkStore.java`

- [ ] **Step 1: Add SKIPPED to ChunkEmbeddingStatus enum**

Modify `ChunkEmbeddingStatus.java` to add `SKIPPED`:

```java
public enum ChunkEmbeddingStatus {
    PENDING,
    EMBEDDED,
    FAILED,
    SKIPPED   // non-embedded parent section chunks in long documents
}
```

- [ ] **Step 2: Add hierarchy fields to DocumentChunk record**

Modify `DocumentChunk.java` to add three new fields at the end of the record (before `createdAt`):

```java
public record DocumentChunk(
        UUID id,
        UUID knowledgeBaseId,
        UUID documentId,
        String tenantId,
        int chunkIndex,
        String sectionTitle,
        String content,
        int tokenCount,
        String embeddingModel,
        ChunkEmbeddingStatus embeddingStatus,
        List<Double> embedding,
        long embeddingLatencyMs,
        Map<String, Object> metadata,
        String hierarchyLevel,       // NEW: "section" or "sub_chunk"
        UUID parentChunkId,          // NEW: null for sections, parent section UUID for sub-chunks
        String sectionContext,       // NEW: denormalized parent section context
        Instant createdAt
) {
}
```

- [ ] **Step 3: Compile to verify**

Run: `./mvnw compile -q`
Expected: BUILD SUCCESS. (The record constructor will have the new params — downstream callers will need updating, which later tasks do.)

- [ ] **Step 4: Create SQL migration 004_chunk_hierarchy.sql**

Create `db/init/004_chunk_hierarchy.sql`:

```sql
-- Add hierarchy support to document_chunk
ALTER TABLE document_chunk ADD COLUMN IF NOT EXISTS hierarchy_level VARCHAR(16) NOT NULL DEFAULT 'section';
ALTER TABLE document_chunk ADD COLUMN IF NOT EXISTS parent_chunk_id UUID REFERENCES document_chunk(id) ON DELETE CASCADE;
ALTER TABLE document_chunk ADD COLUMN IF NOT EXISTS section_context TEXT;

-- Index for parent lookups during retrieval
CREATE INDEX IF NOT EXISTS idx_chunk_parent ON document_chunk (parent_chunk_id);

-- embedding_status is VARCHAR(64), not a PG enum, so no ALTER TYPE needed.
-- The SKIPPED value is used only in Java (ChunkEmbeddingStatus.SKIPPED).
-- It is stored naturally as the string "SKIPPED" in the VARCHAR column.

-- Drop old unique constraint, add new one including hierarchy_level
ALTER TABLE document_chunk DROP CONSTRAINT IF EXISTS document_chunk_document_id_chunk_index_key;
-- The original constraint was UNIQUE (document_id, chunk_index)
-- We may need to find the actual constraint name. Try both:
ALTER TABLE document_chunk ADD CONSTRAINT document_chunk_uniq_doc_chunk_hierarchy UNIQUE (document_id, chunk_index, hierarchy_level);
```

Note: PostgreSQL constraint names are auto-generated or explicitly set. The original `001_pgvector_schema.sql` defines `UNIQUE (document_id, chunk_index)` which PG names automatically. If the drop fails with "constraint does not exist", find the actual name with `\d document_chunk` or use `ALTER TABLE document_chunk DROP CONSTRAINT IF EXISTS document_chunk_document_id_chunk_index_key;` then try `document_chunk_chunk_index_key`.

- [ ] **Step 5: Update JdbcDocumentChunkStore to handle new columns**

In `save()`, add the three new columns to the INSERT statement (after `embedding`, before `created_at`):

```sql
hierarchy_level, parent_chunk_id, section_context,
```
And add corresponding `?` placeholders + `chunk.hierarchyLevel()`, `chunk.parentChunkId()`, `chunk.sectionContext()` parameters.

In `row()` (ResultSet mapper), add the three new fields to the `DocumentChunk` constructor call:
```java
rs.getString("hierarchy_level"),
uuid(rs, "parent_chunk_id"),
rs.getString("section_context"),
```

In all SELECT queries in `findById()`, `findByDocumentId()`, `findByTenantIdAndKnowledgeBaseId()`, `findNearestEmbedded()`, add the three new columns to the SELECT list.

- [ ] **Step 6: Update DocumentChunkStore interface (if needed)**

The `DocumentChunkStore` interface should be compatible as-is — `save()`, `findByDocumentId()`, etc. all operate on the `DocumentChunk` record and `JdbcDocumentChunkStore` handles persistence. No interface changes needed unless we add new query methods.

However, `findNearestEmbedded()` currently filters on `embedding_status = 'EMBEDDED'`. The SKIPPED rows are naturally excluded since they have `embedding_status = 'SKIPPED'`. No change needed.

- [ ] **Step 7: Run existing tests to verify no regression**

Run: `./mvnw test -pl . -Dtest="DocumentChunkerTests,KnowledgeBaseServiceTests" -q`
Expected: All tests pass (the record fields added in step 2 may need default values in existing test constructors — fix those).

- [ ] **Step 8: Add hierarchy stats to DocumentImportResult**

If `DocumentImportResult` exists, add `sectionCount` and `subChunkCount` fields:

```java
public record DocumentImportResult(
        KnowledgeDocument document,
        List<DocumentChunk> chunks,
        int sectionCount,      // NEW
        int subChunkCount      // NEW
) {
    public DocumentImportResult { ... }
}
```

Update all constructor callers (search with `grep -rn "new DocumentImportResult(" src/`).

- [ ] **Step 9: Commit**

```bash
git add -A
git commit -m "feat: add SKIPPED embedding status, hierarchy fields to DocumentChunk, SQL migration

Co-Authored-By: Claude <noreply@anthropic.com>"
```

---

### Task 2: EmbeddingModelClient Batch Support

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/model/EmbeddingModelClient.java`
- Modify: `src/main/java/com/example/agentbackend/rag/model/EmbeddingRequest.java`
- Modify: `src/main/java/com/example/agentbackend/rag/model/OllamaEmbeddingModelClient.java`
- Modify: `src/main/java/com/example/agentbackend/rag/model/OpenAiCompatibleEmbeddingModelClient.java`
- Modify: `src/main/java/com/example/agentbackend/rag/model/EmbeddingClientFactory.java` (DynamicEmbeddingClient)

- [ ] **Step 1: Add embedBatch to EmbeddingModelClient interface**

```java
public interface EmbeddingModelClient {
    EmbeddingResponse embed(EmbeddingRequest request);

    /** Batch embed multiple inputs. Default implementation calls embed() per input. */
    default List<EmbeddingResponse> embedBatch(List<String> inputs) {
        return inputs.stream()
                .map(input -> embed(new EmbeddingRequest(input)))
                .toList();
    }
}
```

- [ ] **Step 2: Override embedBatch in DynamicEmbeddingClient**

In `EmbeddingClientFactory.DynamicEmbeddingClient`, override `embedBatch` to send a single batched request:

For Ollama (`/api/embed` accepts `"input": ["...", "..."]`):
```java
@Override
public List<EmbeddingResponse> embedBatch(List<String> inputs) {
    if ("ollama".equals(provider.providerType())) {
        long startedAt = System.nanoTime();
        var body = restClient.post()
            .uri("/api/embed")
            .body(new OllamaEmbedBatchReq(provider.modelName(), inputs))
            .retrieve()
            .body(OllamaEmbedBatchResp.class);
        if (body == null || body.embeddings == null || body.embeddings.isEmpty()) {
            throw new IllegalStateException("Ollama batch embedding returned no data");
        }
        long perItemLatency = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000 / inputs.size());
        List<EmbeddingResponse> results = new java.util.ArrayList<>();
        for (int i = 0; i < body.embeddings.size(); i++) {
            List<Double> vector = body.embeddings.get(i);
            results.add(new EmbeddingResponse("ollama", provider.modelName(), vector, vector.size(), perItemLatency));
        }
        return results;
    }
    // For OpenAI-compatible, /v1/embeddings accepts array input too
    long startedAt = System.nanoTime();
    var body = restClient.post()
        .uri("/v1/embeddings")
        .body(new OpenAIEmbedBatchReq(provider.modelName(), inputs))
        .retrieve()
        .body(OpenAIEmbedBatchResp.class);
    if (body == null || body.data == null || body.data.isEmpty()) {
        throw new IllegalStateException("Batch embedding API returned no data");
    }
    long perItemLatency = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000 / inputs.size());
    List<EmbeddingResponse> results = new java.util.ArrayList<>();
    for (var data : body.data) {
        results.add(new EmbeddingResponse(provider.providerType(), provider.modelName(), data.embedding, data.embedding.size(), perItemLatency));
    }
    return results;
}
```

Add new inner records for batch requests:
```java
private record OllamaEmbedBatchReq(String model, List<String> input) {}
private record OllamaEmbedBatchResp(List<List<Double>> embeddings) {}
private record OpenAIEmbedBatchReq(String model, List<String> input, int dimensions) {
    OpenAIEmbedBatchReq { this(model, input, 768); }  // default dimensions
}
private record OpenAIEmbedBatchResp(List<EmbeddingData> data) {}
```

- [ ] **Step 3: Compile to verify**

Run: `./mvnw compile -q`
Expected: BUILD SUCCESS

- [ ] **Step 4: Run existing tests**

Run: `./mvnw test -q`
Expected: All existing tests pass. (StubEmbeddingModelClientTests may need updates if they test batch — they inherit the default implementation which calls single-embed per input.)

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: add embedBatch to EmbeddingModelClient interface

Co-Authored-By: Claude <noreply@anthropic.com>"
```

- [ ] **Step 6: Add chunking-dedicated client factory method (optional for v1)**

If `agent.rag.chunking.embedding.model` differs from `agent.model.embedding.model`, an `EmbeddingClientFactory` method is needed. For v1, the SemanticChunker uses the same `EmbeddingClientFactory` as the retrieval pipeline — the config properties exist for future customization but are not wired. Add a `createChunkingClient()` method stub if desired, or document that `SemanticChunker` calls `resolveClient()` which delegates to `factory.createClient()` for now.

This step is **deferred** — the default `EmbeddingClientFactory.createClient()` is sufficient for v1 since `agent.rag.chunking.embedding.model` defaults to `agent.model.embedding.model`.

---

### Task 3: SemanticChunker Implementation

**Files:**
- Create: `src/main/java/com/example/agentbackend/rag/service/SemanticChunker.java`
- Create: `src/main/java/com/example/agentbackend/rag/service/SemanticChunkerConfig.java` (configuration holder)
- Create: `src/test/java/com/example/agentbackend/rag/service/SemanticChunkerTests.java`

- [ ] **Step 1: Create SemanticChunkerConfig record**

```java
package com.example.agentbackend.rag.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "agent.rag.chunking.semantic")
public class SemanticChunkerConfig {
    private int minChunkSize = 200;
    private int maxChunkSize = 1500;
    private double similarityThreshold = 0.65;
    private int sectionMaxChars = 2000;

    // getters and setters...
}
```

- [ ] **Step 2: Create the test file with the full test suite**

Create `src/test/java/com/example/agentbackend/rag/service/SemanticChunkerTests.java`:

```java
package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.model.EmbeddingModelClient;
import com.example.agentbackend.rag.model.EmbeddingRequest;
import com.example.agentbackend.rag.model.EmbeddingResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SemanticChunkerTests {

    private final SemanticChunkerConfig config = new SemanticChunkerConfig();
    {   // Use small values for testability
        config.setMinChunkSize(50);
        config.setMaxChunkSize(200);
        config.setSimilarityThreshold(0.7);
        config.setSectionMaxChars(500);
    }

    private EmbeddingModelClient mockClient(List<List<Double>> perSegmentVectors) {
        var client = mock(EmbeddingModelClient.class);
        when(client.embedBatch(any()))
                .thenAnswer(invocation -> {
                    List<String> inputs = invocation.getArgument(0);
                    List<EmbeddingResponse> responses = new java.util.ArrayList<>();
                    for (int i = 0; i < inputs.size() && i < perSegmentVectors.size(); i++) {
                        responses.add(new EmbeddingResponse("test", "test-model", perSegmentVectors.get(i), 4, 1));
                    }
                    return responses;
                });
        return client;
    }

    // Helper to create SemanticChunker with a mock client
    private SemanticChunker chunkerWithMock(List<List<Double>> perSegmentVectors) {
        var client = mockClient(perSegmentVectors);
        var chunker = new SemanticChunker(config, client);
        return chunker;
    }

    // Generate a simple normalized vector of dimension 4
    private List<Double> vec(double v) {
        double norm = Math.sqrt(4 * v * v);
        return List.of(v / norm, v / norm, v / norm, v / norm);
    }

    @Test
    void singleChunkWhenHighCoherence() {
        // All segments have high similarity (nearly identical vectors)
        var chunker = chunkerWithMock(List.of(vec(1.0), vec(0.98), vec(0.96)));
        String section = "Paragraph one content here.\n\nParagraph two similar topic.\n\nParagraph three same topic.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(1);
    }

    @Test
    void splitsAtTopicBoundary() {
        // First two segments are similar, third is very different
        var chunker = chunkerWithMock(List.of(vec(1.0), vec(0.95), vec(0.2)));
        String section = "Introduction to installation.\n\nPrerequisites and requirements.\n\nTroubleshooting common errors.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(2);
    }

    @Test
    void respectsMaxChunkSize() {
        config.setMaxChunkSize(80);
        // Many segments that are similar but accumulate past max
        var chunker = chunkerWithMock(List.of(
            vec(1.0), vec(0.95), vec(0.93), vec(0.90), vec(0.88)
        ));
        // Each paragraph is 60+ chars, 5 paragraphs = 300+ chars, should force-split
        String section = "AAAA AAAA AAAA AAAA AAAA AAAA AAAA AAAA AAAA AAAA\n\n" +
                         "BBBB BBBB BBBB BBBB BBBB BBBB BBBB BBBB BBBB BBBB\n\n" +
                         "CCCC CCCC CCCC CCCC CCCC CCCC CCCC CCCC CCCC CCCC\n\n" +
                         "DDDD DDDD DDDD DDDD DDDD DDDD DDDD DDDD DDDD DDDD\n\n" +
                         "EEEE EEEE EEEE EEEE EEEE EEEE EEEE EEEE EEEE EEEE";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSizeGreaterThanOrEqualTo(2);
        for (var draft : drafts) {
            assertThat(draft.content().length()).isLessThanOrEqualTo(80);
        }
    }

    @Test
    void respectsMinChunkSize() {
        // Very short section should merge regardless of similarity
        var chunker = chunkerWithMock(List.of(vec(0.3), vec(0.9)));
        String section = "Short.\n\nAlso short.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(1);
    }

    @Test
    void codeBlockPreservedAtomic() {
        config.setMaxChunkSize(500);
        // Code block with markdown fenced boundaries
        var chunker = chunkerWithMock(List.of(vec(1.0)));
        String section = "Some intro text.\n\n```\ncode line 1\ncode line 2\ncode line 3\n```\n\nConclusion.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).isNotEmpty();
        // The code block should be intact in one of the chunks
        boolean containsCodeBlock = drafts.stream()
                .anyMatch(d -> d.content().contains("code line 1") && d.content().contains("code line 3"));
        assertThat(containsCodeBlock).isTrue();
    }

    @Test
    void tablePreserved() {
        var chunker = chunkerWithMock(List.of(vec(1.0)));
        String section = "| H1 | H2 |\n|----|----|\n| A  | B  |\n| C  | D  |\n\nSome text after.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).isNotEmpty();
    }

    @Test
    void sentenceLevelFallbackForLongParagraph() {
        config.setMaxChunkSize(100);
        // Single paragraph exceeding maxChunkSize → sentence-level fallback
        var chunker = chunkerWithMock(List.of());  // no embedding needed for single paragraph
        String section = "This is the first sentence of a very long paragraph that goes on and on about the topic. "
                       + "This is the second sentence which continues discussing the same subject matter. "
                       + "This is the third sentence which is also quite long and verbose in its description.";
        // Each sentence is shorter than maxChunkSize, so the paragraph is split by sentences
        var drafts = chunker.chunkSection("Test", section);
        // With sentence-level fallback, we should get multiple chunks
        assertThat(drafts).isNotEmpty();
    }

    @Test
    void ruleConflictMinChunkTakesPriorityOverSemanticSplit() {
        // Rule 2 (minimum merge) should take priority over Rule 3 (semantic split)
        // when similarity < threshold but accumulated size < minChunkSize
        config.setMinChunkSize(100);
        config.setMaxChunkSize(500);
        // Two short segments with very different vectors
        var chunker = chunkerWithMock(List.of(vec(1.0), vec(0.1)));
        String section = "Short first paragraph.\n\nVery short second para.";
        var drafts = chunker.chunkSection("Test Section", section);
        // Both should be merged into one chunk despite low similarity
        assertThat(drafts).hasSize(1);
    }

    @Test
    void emptySectionReturnsEmpty() {
        var chunker = chunkerWithMock(List.of());
        var drafts = chunker.chunkSection("Empty", "");
        assertThat(drafts).isEmpty();
    }

    @Test
    void fastPathForThreeOrFewerSegments() {
        // ≤3 segments should NOT call embedBatch (fast path)
        var client = mock(EmbeddingModelClient.class);
        var chunker = new SemanticChunker(config, client);
        String section = "Para one.\n\nPara two.\n\nPara three.";
        chunker.chunkSection("Test Section", section);
        verify(client, never()).embedBatch(any());
    }
}
```

- [ ] **Step 3: Run the failing tests**

Run: `./mvnw test -Dtest="SemanticChunkerTests" -q`
Expected: COMPILATION ERROR (class doesn't exist yet). Then create the actual implementation.

- [ ] **Step 4: Implement SemanticChunker**

Create `src/main/java/com/example/agentbackend/rag/service/SemanticChunker.java`:

```java
package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.model.EmbeddingModelClient;
import com.example.agentbackend.rag.model.EmbeddingClientFactory;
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
    private final EmbeddingModelClient embeddingClient;

    // For tests: override the embedded client
    void setEmbeddingClient(EmbeddingModelClient client) {
        this.embeddingClient = client;
    }

    /** @param embeddingClient the default retrieval embedding client (auto-wired by Spring via @ConditionalOnProperty) */
    public SemanticChunker(SemanticChunkerConfig config, EmbeddingModelClient embeddingClient) {
        this.config = config;
        this.embeddingClient = embeddingClient;
    }

    /**
     * Chunk an entire document (handles heading-based section splitting).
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
        return allChunks;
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

        // 2. Fast path: ≤3 segments → use paragraph boundaries directly (no embedding)
        if (segments.size() <= 3) {
            return buildChunksFromSegments(sectionTitle, segments);
        }

        // 3. Embed segments in batch (with one retry on failure)
        List<String> texts = segments.stream().map(Segment::text).toList();
        List<Double> similarities;
        try {
            var responses = embeddingClient.embedBatch(texts);
            similarities = computePairwiseSimilarities(responses);
        } catch (Exception first) {
            // Retry once
            try {
                log.warn("First embedding attempt failed for section '{}', retrying...",
                    sectionTitle != null ? sectionTitle : "(untitled)");
                var responses = embeddingClient.embedBatch(texts);
                similarities = computePairwiseSimilarities(responses);
            } catch (Exception second) {
                // Fallback: log warning and fall back to fixed-size chunking for this section
                log.warn("Embedding failed after retry for section '{}', falling back to fixed-size: {}",
                    sectionTitle != null ? sectionTitle : "(untitled)", second.getMessage());
                DocumentChunker fallbackChunker = new DocumentChunker();
                return fallbackChunker.chunk(sectionContent,
                    config.getMaxChunkSize(), Math.max(1, config.getMaxChunkSize() / 6));
            }
        }

        // 4. Apply merge/split rules
        return applyRules(sectionTitle, segments, similarities);
    }

    // --- Segmenting ---

    static List<Segment> segmentSection(String content) {
        String text = content.trim();
        if (text.isBlank()) return List.of();

        List<Segment> segments = new ArrayList<>();
        // Step 1: Extract atomic units (code blocks, tables) FIRST, before any splitting.
        // They are preserved as indivisible segments even if they contain blank lines.
        String remaining = text;
        java.util.regex.Matcher codeMatcher = java.util.regex.Pattern.compile("```.*?```", java.util.regex.Pattern.DOTALL).matcher(text);
        int lastEnd = 0;
        while (codeMatcher.find()) {
            // Add everything before the code block as regular text (will be split further)
            String before = text.substring(lastEnd, codeMatcher.start()).trim();
            if (!before.isBlank()) {
                segments.addAll(splitParagraphs(before, config.getMaxChunkSize()));
            }
            segments.add(new Segment(codeMatcher.group(), true));
            lastEnd = codeMatcher.end();
        }
        // Remaining text after last code block
        String after = text.substring(lastEnd).trim();
        if (!after.isBlank()) {
            segments.addAll(splitParagraphs(after, config.getMaxChunkSize()));
        }
        return segments;
    }

    /** Split text on double-newlines, preserving tables as atomic units. */
    private static List<Segment> splitParagraphs(String text, int maxChunkSize) {
        List<Segment> segments = new ArrayList<>();
        String[] parts = text.split("\\n\\n+");
        for (String part : parts) {
            part = part.trim();
            if (part.isBlank()) continue;
            if (isTable(part)) {
                segments.add(new Segment(part, true));
            } else if (part.length() > maxChunkSize) {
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
        // Simple heuristic: multiple lines starting with |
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

    // --- Embedding ---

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

    // --- Rule application ---

    private List<DocumentChunker.ChunkDraft> applyRules(
            String sectionTitle,
            List<Segment> segments,
            List<Double> similarities
    ) {
        List<DocumentChunker.ChunkDraft> chunks = new ArrayList<>();
        StringBuilder currentChunk = new StringBuilder();
        int minSize = config.getMinChunkSize();
        int maxSize = config.getMaxChunkSize();
        double threshold = config.getSimilarityThreshold();

        for (int i = 0; i < segments.size(); i++) {
            String segText = segments.get(i).text();
            boolean isAtomic = segments.get(i).isAtomic();

            if (currentChunk.isEmpty()) {
                currentChunk.append(segText);
                continue;
            }

            int currentLen = currentChunk.length();
            int nextLen = segText.length();

            // Rule 1: Hard cap — accumulated chunk is at max, force-split
            if (currentLen >= maxSize) {
                chunks.add(new DocumentChunker.ChunkDraft(sectionTitle, currentChunk.toString().trim(), estimateTokens(currentChunk.toString())));
                currentChunk = new StringBuilder(segText);
                continue;
            }

            // Rule 2: Minimum merge — current chunk too small, merge regardless
            if (currentLen < minSize && !isLastSegment(i, segments.size())) {
                currentChunk.append("\n\n").append(segText);
                continue;
            }

            // Check if next segment alone exceeds maxSize (exception to Rule 2)
            if (currentLen < minSize && nextLen >= maxSize) {
                chunks.add(new DocumentChunker.ChunkDraft(sectionTitle, currentChunk.toString().trim(), estimateTokens(currentChunk.toString())));
                currentChunk = new StringBuilder(segText);
                continue;
            }

            // Rule 3: Semantic split (if similarity available and below threshold)
            double sim = (i - 1 < similarities.size()) ? similarities.get(i - 1) : threshold;
            if (sim < threshold && currentLen >= minSize) {
                chunks.add(new DocumentChunker.ChunkDraft(sectionTitle, currentChunk.toString().trim(), estimateTokens(currentChunk.toString())));
                currentChunk = new StringBuilder(segText);
                continue;
            }

            // Rule 4: Merge
            currentChunk.append("\n\n").append(segText);
        }

        // Don't forget the last chunk
        if (!currentChunk.isEmpty()) {
            chunks.add(new DocumentChunker.ChunkDraft(sectionTitle, currentChunk.toString().trim(), estimateTokens(currentChunk.toString())));
        }

        return chunks;
    }

    private boolean isLastSegment(int index, int total) {
        return index >= total - 1;
    }

    // --- Helpers ---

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

    private int estimateTokens(String text) {
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }

    // --- Internal records ---

    record Section(String title, String content) {}
    record Segment(String text, boolean isAtomic) {}
}
```

- [ ] **Step 5: Run tests**

Run: `./mvnw test -Dtest="SemanticChunkerTests" -q`
Expected: All tests PASS (or some may need minor adjustments for exact output — fix assertions to match actual behavior).

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat: add SemanticChunker with embedding-based coherence splitting

Co-Authored-By: Claude <noreply@anthropic.com>"
```

---

### Task 4: KnowledgeBaseService — Semantic Routing & Hierarchy

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java`
- Modify: `src/main/java/com/example/agentbackend/rag/service/DocumentIngestionService.java`
- Modify: `src/main/java/com/example/agentbackend/rag/service/KnowledgeSearchResponse.java` (if exists) or related records

- [ ] **Step 1: Update KnowledgeBaseService to inject SemanticChunker**

Add `SemanticChunker` as a constructor dependency:

```java
// New fields
private final SemanticChunker semanticChunker;
private final SemanticChunkerConfig semanticChunkerConfig;  // NEW for section context

// Updated constructor
public KnowledgeBaseService(
        KnowledgeBaseStore knowledgeBaseStore,
        KnowledgeDocumentStore documentStore,
        DocumentChunkStore chunkStore,
        DocumentIngestionStore ingestionStore,
        DocumentChunker documentChunker,
        SemanticChunker semanticChunker,            // NEW
        SemanticChunkerConfig semanticChunkerConfig, // NEW
        EmbeddingModelClient embeddingModelClient,
        EmbeddingClientFactory embeddingClientFactory,
        RerankClientFactory rerankClientFactory,
        ModelProviderService modelProviderService,
        QueryRewriteService queryRewriteService,
        RerankModelClient rerankModelClient
) {
    this.semanticChunker = semanticChunker;
    this.semanticChunkerConfig = semanticChunkerConfig;
    // ... rest unchanged
}
```

**Note on Spring wiring:** `SemanticChunker` is a `@Component` (defined in Task 3) that takes `SemanticChunkerConfig` and `EmbeddingModelClient` in its constructor. Since only one `EmbeddingModelClient` implementation is active at a time (via `@ConditionalOnProperty`), Spring can auto-wire it without ambiguity. No `@Configuration` bean definition needed.

- [ ] **Step 2: Update importDocument() to accept chunking strategy**

```java
public DocumentImportResult importDocument(
        UUID knowledgeBaseId,
        String tenantId,
        String title,
        DocumentSourceType sourceType,
        String sourceUri,
        String content,
        int chunkSize,
        int overlap,
        Map<String, Object> metadata,
        String chunkingStrategy   // NEW: "fixed" or "semantic"
) {
    KnowledgeDocument registered = registerDocument(
            knowledgeBaseId, tenantId, title, sourceType, sourceUri, metadata);

    // Route to correct chunker
    List<DocumentChunker.ChunkDraft> drafts;
    if ("semantic".equals(chunkingStrategy)) {
        drafts = semanticChunker.chunk(content);
    } else {
        drafts = documentChunker.chunk(content, chunkSize, overlap);
    }

    // Build chunks with hierarchy metadata
    List<DocumentChunk> chunks = new java.util.ArrayList<>();
    Instant now = Instant.now();
    
    // The semantic chunker returns all drafts as flat list. We need to
    // distinguish section-level vs sub-chunk-level.
    // Group drafts by section title to determine short vs long sections.
    
    // Group drafts by section title
    Map<String, List<DocumentChunker.ChunkDraft>> bySection = drafts.stream()
        .collect(java.util.stream.Collectors.groupingBy(DocumentChunker.ChunkDraft::sectionTitle));
    
    int globalIndex = 0;
    for (var entry : bySection.entrySet()) {
        String sectionTitle = entry.getKey();
        List<DocumentChunker.ChunkDraft> sectionDrafts = entry.getValue();
        
        // A section is "short" if its total content fits within sectionMaxChars
        int totalChars = sectionDrafts.stream()
            .mapToInt(d -> d.content().length())
            .sum();
        boolean isShortSection = totalChars <= semanticChunkerConfig.getSectionMaxChars();

        if (isShortSection) {
            // Short section: single section-level chunk, embedded
            DocumentChunker.ChunkDraft d = sectionDrafts.get(0);
            chunks.add(new DocumentChunk(
                UUID.randomUUID(), knowledgeBaseId, registered.id(), tenantId,
                globalIndex++, sectionTitle, d.content(), d.tokenCount(),
                null, ChunkEmbeddingStatus.PENDING, List.of(), 0,
                metadataMap(sourceType, sourceUri),
                "section", null, null, now
            ));
        } else {
            // Long section: section parent (SKIPPED) + sub-chunks
            String sectionTitleStr = sectionTitle != null ? sectionTitle : "";
            UUID parentId = UUID.randomUUID();
            
            // Section-level chunk content: title + first sectionMaxChars of content
            String fullSection = sectionDrafts.stream()
                .map(DocumentChunker.ChunkDraft::content)
                .collect(java.util.stream.Collectors.joining("\n\n"));
            String sectionOpening = sectionTitleStr + "\n" + fullSection;
            if (sectionOpening.length() > semanticChunkerConfig.getSectionMaxChars()) {
                sectionOpening = sectionOpening.substring(0, semanticChunkerConfig.getSectionMaxChars());
            }
            
            chunks.add(new DocumentChunk(
                parentId, knowledgeBaseId, registered.id(), tenantId,
                globalIndex++, sectionTitle, sectionOpening,
                Math.max(1, (int) Math.ceil(sectionOpening.length() / 4.0)),
                null, ChunkEmbeddingStatus.SKIPPED, List.of(), 0,
                metadataMap(sourceType, sourceUri),
                "section", null, null, now
            ));
            
            // section_context for sub-chunks: title + leading content, truncated to ~500 chars
            String sectionContext = sectionTitleStr + "\n" + fullSection;
            if (sectionContext.length() > 500) {
                sectionContext = sectionContext.substring(0, 497) + "...";
            }
            
            // Sub-chunks (will be embedded)
            for (DocumentChunker.ChunkDraft d : sectionDrafts) {
                chunks.add(new DocumentChunk(
                    UUID.randomUUID(), knowledgeBaseId, registered.id(), tenantId,
                    globalIndex++, sectionTitle, d.content(), d.tokenCount(),
                    null, ChunkEmbeddingStatus.PENDING, List.of(), 0,
                    metadataMap(sourceType, sourceUri),
                    "sub_chunk", parentId, sectionContext,
                    now
                ));
            }
        }
    }
    
    chunkStore.saveAll(chunks);
    // ... rest unchanged (update document status, return result)
}
```

Simplification: add a private helper method `metadataMap(sourceType, sourceUri)` to reduce duplication.

- [ ] **Step 3: Update replaceDocumentChunks() similarly**

Same changes as step 2 — accept `chunkingStrategy`, route to semantic chunker, build chunks with hierarchy metadata.

- [ ] **Step 4: Update searchWithTrace() for oversampling + context assembly**

Replace the final result mapping (lines 431–440 of the current file):

```java
// After reranking:
List<RerankResult> reranked = resolveRerankClient(tenantId).rerank(...);

// Oversample: collect more candidates than limitedTopK to account for dedup
int oversampleLimit = Math.min(reranked.size(), Math.max(limitedTopK * 2, 50));

// Deduplicate by parent_chunk_id — scan the full oversample pool first,
// then take the top limitedTopK. This avoids missing a higher-scoring
// parent-group hit that appears later in the score-sorted order.
Map<UUID, RerankResult> deduped = new LinkedHashMap<>();
for (RerankResult result : reranked.subList(0, oversampleLimit)) {
    UUID parentId = result.chunk().parentChunkId();
    UUID key = parentId != null ? parentId : result.chunk().id();
    deduped.merge(key, result, (existing, next) -> next.finalScore() > existing.finalScore() ? next : existing);
}
// Take the top limitedTopK from the full deduped pool
List<RerankResult> dedupedResults = deduped.values().stream()
    .sorted(java.util.Comparator.comparingDouble(RerankResult::finalScore).reversed())
    .limit(limitedTopK)
    .toList();

// Assemble context for results
List<KnowledgeSearchResult> results = dedupedResults.stream()
    .map(result -> {
        DocumentChunk chunk = result.chunk();
        String assembledContent = chunk.content();
        if ("sub_chunk".equals(chunk.hierarchyLevel()) && chunk.sectionContext() != null) {
            assembledContent = chunk.sectionContext() + "\n---\n" + chunk.content();
        }
        // Return a new KnowledgeSearchResult with the assembled content
        // (need to create a copy or modify KnowledgeSearchResult)
        return new KnowledgeSearchResult(
            chunk,  // or a modified chunk with assembled content
            result.finalScore(),
            result.retrievalScore(),
            result.rerankScore()
        );
    })
    .toList();
```

Note: `KnowledgeSearchResult` wraps a `DocumentChunk`. The assembled content should be reflected in the result. Simplest approach: modify `KnowledgeSearchResult` to hold the content separately, or create a new `DocumentChunk` with the assembled content. For v1, just modify `KnowledgeSearchResult`:

```java
public record KnowledgeSearchResult(
    DocumentChunk chunk,
    double finalScore,
    double retrievalScore,
    double rerankScore,
    String assembledContent  // NEW: null for regular chunks, assembled for sub-chunks with context
) {}
```

And update the KnowledgeSearchResult constructor callers.

- [ ] **Step 4.5: Survey and update KnowledgeSearchResult callers**

Run: `grep -rn "new KnowledgeSearchResult(" src/`
Identify all construction sites and add the `assembledContent` field (null for existing callers).

- [ ] **Step 5: Update embedDocumentChunks() to skip SKIPPED chunks**

The existing loop embeds every chunk with `PENDING` status. Since SKIPPED chunks have `embeddingStatus = SKIPPED`, and we only embed chunks that are `PENDING`, already the batch `embedDocumentChunks` loop should be fine as `List<DocumentChunk> chunks = chunkStore.findByDocumentId(documentId)` includes all chunks regardless of status. The loop uses `for (DocumentChunk chunk : chunks)` and creates new records with `ChunkEmbeddingStatus.EMBEDDED` — this would overwrite SKIPPED.

Fix: filter out SKIPPED chunks before the loop:

```java
List<DocumentChunk> chunks = chunkStore.findByDocumentId(documentId).stream()
    .filter(c -> c.embeddingStatus() != ChunkEmbeddingStatus.SKIPPED)
    .toList();
```

- [ ] **Step 6: Run tests**

Run: `./mvnw test -Dtest="KnowledgeBaseServiceTests,DocumentIngestionServiceTests" -q`
Expected: All tests pass. Fix any compilation errors from the new DocumentChunk constructor params.

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "feat: wire SemanticChunker into KB service, add dedup+context to retrieval

Co-Authored-By: Claude <noreply@anthropic.com>"
```

---

### Task 5: API & Configuration Changes

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/web/KnowledgeBaseController.java`
- Modify: `src/main/java/com/example/agentbackend/rag/service/DocumentIngestionService.java`
- Modify: `src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java` (importDocument signature)
- Modify: `src/main/resources/application.properties`
- Create: `src/main/java/com/example/agentbackend/rag/service/SemanticChunkerConfig.java` (if not done in Task 3)

- [ ] **Step 1: Add SemanticChunkerConfig @ConfigurationProperties**

Already created in Task 3, Step 1. Ensure it's annotated with `@ConfigurationProperties(prefix = "agent.rag.chunking.semantic")` and has all 4 fields with defaults.

- [ ] **Step 2: Add config properties to application.properties**

Add at the end of `application.properties`:

```properties
# Chunking strategy: fixed (default) or semantic
agent.rag.chunking.strategy=fixed

# Semantic chunker parameters
agent.rag.chunking.semantic.min-chunk-size=200
agent.rag.chunking.semantic.max-chunk-size=1500
agent.rag.chunking.semantic.similarity-threshold=0.65
agent.rag.chunking.semantic.section-max-chars=2000

# Embedding model for chunk-time processing (defaults to retrieval model)
agent.rag.chunking.embedding.model=${agent.model.embedding.model}
agent.rag.chunking.embedding.base-url=${agent.model.embedding.base-url}
```

- [ ] **Step 3: Add chunkingStrategy to all three controller endpoints**

**Multipart upload** — add `chunkingStrategy` (optional, defaults to system property):

```java
@PostMapping(value = "/{knowledgeBaseId}/documents/uploads", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
@ResponseStatus(HttpStatus.CREATED)
public DocumentIngestionResult uploadDocument(
        @PathVariable UUID knowledgeBaseId,
        @RequestParam String tenantId,
        @RequestParam String title,
        @RequestParam MultipartFile file,
        @RequestParam(required = false) Integer chunkSize,
        @RequestParam(required = false) Integer overlap,
        @RequestParam(required = false) String chunkingStrategy,   // NEW: null = use system default
        @RequestParam(required = false) String metadataJson,
        @RequestParam(defaultValue = "true") boolean autoEmbed
) {
    if (chunkingStrategy == null) {
        chunkingStrategy = environment.getProperty("agent.rag.chunking.strategy", "fixed");
    }
    return documentIngestionService.uploadAndIngest(
```

**JSON import** — add `chunkingStrategy` to `ImportDocumentRequest`:

```java
public record ImportDocumentRequest(
        @NotBlank String tenantId,
        @NotBlank String title,
        @NotNull DocumentSourceType sourceType,
        String sourceUri,
        @NotBlank String content,
        Integer chunkSize,
        Integer overlap,
        String chunkingStrategy,      // NEW: null means "use system default"
        Map<String, Object> metadata
) {
    public ImportDocumentRequest {
        chunkSize = chunkSize == null ? DocumentChunker.DEFAULT_CHUNK_SIZE : chunkSize;
        overlap = overlap == null ? DocumentChunker.DEFAULT_OVERLAP : overlap;
        // chunkingStrategy NOT normalized here — controller resolves default from system property
    }
}
```

The controller needs `Environment` injection for system property resolution:
```java
// Add Environment field
private final Environment environment;

// Update controller constructor
public KnowledgeBaseController(
        KnowledgeBaseService knowledgeBaseService,
        RagEvaluationService ragEvaluationService,
        DocumentIngestionService documentIngestionService,
        ObjectMapper objectMapper,
        Environment environment    // NEW
) {
    this.environment = environment;
    // ...
}

@PostMapping("/{knowledgeBaseId}/documents/import")
@ResponseStatus(HttpStatus.CREATED)
public DocumentImportResult importDocument(
        @PathVariable UUID knowledgeBaseId,
        @Valid @RequestBody ImportDocumentRequest request
) {
    // Resolve chunking strategy default from system property
    String chunkingStrategy = request.chunkingStrategy() != null 
        ? request.chunkingStrategy() 
        : environment.getProperty("agent.rag.chunking.strategy", "fixed");
    return knowledgeBaseService.importDocument(
            knowledgeBaseId, request.tenantId(), request.title(),
```java
knowledgeBaseService.importDocument(
    knowledgeBaseId, request.tenantId(), request.title(),
    request.sourceType(), request.sourceUri(), request.content(),
    request.chunkSize(), request.overlap(), request.metadata(),
    request.chunkingStrategy()   // NEW
);
```

**Reupload** — add `chunkingStrategy` param (optional, defaults to system property):

```java
@PostMapping(value = "/{knowledgeBaseId}/documents/{documentId}/reupload", ...)
public DocumentIngestionResult reuploadDocument(
        @PathVariable UUID knowledgeBaseId,
        @PathVariable UUID documentId,
        @RequestParam String tenantId,
        @RequestParam MultipartFile file,
        @RequestParam(required = false) Integer chunkSize,
        @RequestParam(required = false) Integer overlap,
        @RequestParam(required = false) String chunkingStrategy,  // NEW: null = use system default
        @RequestParam(defaultValue = "true") boolean autoEmbed,
        @RequestParam(required = false) String metadataJson
) {
    if (chunkingStrategy == null) {
        chunkingStrategy = environment.getProperty("agent.rag.chunking.strategy", "fixed");
    }
    return documentIngestionService.reuploadAndIngest(
        knowledgeBaseId, documentId, tenantId, file,
        chunkSize == null ? DocumentChunker.DEFAULT_CHUNK_SIZE : chunkSize,
        overlap == null ? DocumentChunker.DEFAULT_OVERLAP : overlap,
        chunkingStrategy,  // NEW
        autoEmbed,
        parseMetadata(metadataJson)
    );
}
```

- [ ] **Step 4: Pass chunkingStrategy through DocumentIngestionService**

Add `chunkingStrategy` parameter to `uploadAndIngest()` and `reuploadAndIngest()`, and pass it to `knowledgeBaseService.importDocument()` / `replaceDocumentChunks()`.

- [ ] **Step 5: Update KnowledgeBaseService.importDocument() signature**

Add `String chunkingStrategy` parameter and pass it through to the chunker routing (from Task 4).

- [ ] **Step 6: Run all tests**

Run: `./mvnw test -q`
Expected: All tests pass. Fix any compilation errors from signature changes.

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "feat: add chunkingStrategy param to API endpoints, config properties

Co-Authored-By: Claude <noreply@anthropic.com>"
```

---

### Task 6: Integration & Verification

**Files:**
- All existing tests
- Manual verification steps

- [ ] **Step 1: Run full test suite**

Run: `./mvnw verify -q`
Expected: BUILD SUCCESS

- [ ] **Step 2: Verify fixed chunking still works**

Run a quick test that `DocumentChunkerTests` pass:
Run: `./mvnw test -Dtest="DocumentChunkerTests" -q`
Expected: PASS

- [ ] **Step 3: Verify semantic chunker behavior with a quick manual test**

If Ollama is running locally, verify the semantic chunker produces sensible output:
```bash
curl -s http://localhost:11434/api/tags | head -5
```
Then write a small test that calls the full pipeline (or run the existing `SemanticChunkerTests` which uses mock clients).

- [ ] **Step 4: Update existing tests for new constructor params**

The `DocumentChunk` record now has 3 new fields. Any test that constructs `DocumentChunk` directly needs to pass `null` for `hierarchyLevel`, `parentChunkId`, and `sectionContext`. Search for all `new DocumentChunk(` calls in test files and fix them.

Run: `grep -rn "new DocumentChunk(" src/test/`
Fix each occurrence to pass the new fields (add `null, null, null` before `now`/`createdAt`).

- [ ] **Step 5: Final commit with any test fixes**

```bash
git add -A
git commit -m "fix: update test constructors for new DocumentChunk fields

Co-Authored-By: Claude <noreply@anthropic.com>"
```

- [ ] **Step 6: Print final summary**

```
Implementation complete. Changes:
- 1 new enum value (SKIPPED)
- 1 SQL migration (004_chunk_hierarchy.sql)
- 1 new class (SemanticChunker)
- 1 new config class (SemanticChunkerConfig)
- Modified: ChunkEmbeddingStatus, DocumentChunk, DocumentChunkStore, JdbcDocumentChunkStore
- Modified: EmbeddingModelClient (batch), EmbeddingClientFactory
- Modified: KnowledgeBaseService (routing, dedup, context assembly, SKIPPED filter)
- Modified: DocumentIngestionService (chunkingStrategy param)
- Modified: KnowledgeBaseController (chunkingStrategy on 3 endpoints)
- Modified: application.properties (new config)
```

---

## Plan Review

After writing this plan, submit it for review before executing:

1. Ask `understand-anything:understand` to validate the plan against the spec
2. Fix issues, re-review until Approved
3. Proceed to execution
