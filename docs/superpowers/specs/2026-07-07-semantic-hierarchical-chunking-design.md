# Semantic-Hierarchical Chunking for RAG

**Date:** 2026-07-07
**Status:** Draft
**Author:** AI-assisted design

## 1. Problem Statement

The current `DocumentChunker` uses a fixed-size sliding window (500 chars, 80 overlap) over Markdown-heading-delimited sections. For large, well-structured documents (SOPs, technical manuals), this produces:

- **Too many chunks** — a 100-page manual generates 200+ uniform fragments
- **Missing context** — meaningful content units (procedures, code examples, configuration blocks) are split across chunks, so neither half retrieves well

The chunker is semantically blind: it cuts at character boundaries rather than content boundaries.

## 2. Goals

1. Chunks align with natural content boundaries (paragraphs, topics, procedures)
2. Retrieved passages carry their section context (headings + surrounding structure)
3. No regression in ingestion speed for small/medium documents — measurable criteria:
   - Documents under 50 KB: ingestion completes within 2× the fixed-strategy baseline
   - Documents 50–500 KB: ingestion completes within 3× the fixed-strategy baseline
   - (The fixed-strategy baseline is purely a string-splitter; pay the 2–3× multiplier for the embedding model round-trips that enable semantic quality)
4. Backward-compatible — existing `fixed` strategy unchanged, documents ingested under the old strategy remain usable

## 3. Non-Goals

- ML-based reranking at retrieval time (the existing hybrid scorer is sufficient for now)
- LLM-based chunking (Ollama is available but the embedding-model approach avoids latency/cost for bulk ingestion)
- Real-time document editing or partial re-chunking
- Multi-modal chunking (images, tables as separate chunk types)

## 4. Architecture Overview

A new `SemanticChunker` replaces the fixed-size sliding window within each section. The embedding model (same as retrieval, or a configurable alternative) measures semantic coherence between paragraph candidates. Split points fall at topic boundaries instead of character counts.

Additionally, a hierarchical metadata layer attaches parent section context to each sub-chunk, solving the "missing context" problem at retrieval time without re-embedding.

```
Document
  └─ Section A (heading: "Installation")
       └─ chunk A1 (semantically coherent topic group)
       └─ chunk A2 (semantically coherent topic group)
            └─ sectionContext: "Installation — Prerequisites..."
  └─ Section B (heading: "Configuration")
       └─ chunk B1 ...
```

## 5. Detailed Design

### 5.1 Chunking Algorithm

**`SemanticChunker`** — new class alongside the existing `DocumentChunker`.

#### Input processing:
1. Receive the extracted document text (same as today)
2. Split on Markdown headings (`^#{1,6}\s+`) → retain section hierarchy
3. For each section, proceed with semantic splitting

#### Semantic splitting (per section):
1. **Segment the section text** into candidate units:
   - **Primary segmentation:** Split on double-newline (`\n\n`) → paragraphs. Code blocks (triple-backtick delimited) and markdown tables are detected first and preserved as atomic units *before* paragraph splitting — they are never split internally.
   - **Sentence-level fallback:** Only if a paragraph exceeds `maxChunkSize` on its own, it is further segmented on sentence boundaries (`.`, `!`, `?` + whitespace). This avoids over-fragmenting normal prose while still handling very long paragraphs.
2. **Embed segments (batched):** Instead of embedding one segment at a time, collect all segments for the section and send them to the embedding model as a single batch request. If the embedding model supports batching (Ollama `/api/embed` does, OpenAI-compatible `/v1/embeddings` does), this reduces HTTP round-trips from O(n) to O(1) per section.
3. **Fast path for sections with ≤3 segments:** No embedding needed — use paragraph boundaries directly. A 2-paragraph section never needs semantic analysis; the boundary is trivially at the paragraph split. This avoids unnecessary embedding calls for small sections.
4. **Compute similarity deltas** between consecutive segment embeddings (cosine)
5. **Apply merge/split rules in this priority order** (evaluated top-to-bottom):
   - **Rule 1 (hard cap):** If `accumulated_chunk_size ≥ maxChunkSize`, force-split at the nearest segment boundary in the accumulated content. Do not split mid-code-block or mid-table.
   - **Rule 2 (minimum merge):** If `accumulated_chunk_size < minChunkSize` AND there is a next segment, merge it regardless of similarity. (Exception: if the next segment alone already exceeds `maxChunkSize`, emit the accumulated chunk as-is.)
   - **Rule 3 (semantic split):** If `similarity(seg_i, seg_{i+1}) < threshold` AND `accumulated_chunk_size ≥ minChunkSize`, start a new chunk.
   - **Rule 4 (merge):** Otherwise, merge into current chunk.

#### Atomic unit preservation:
Code blocks (triple-backtick delimited) and markdown tables are treated as indivisible segments — they are never split mid-line. If a code block or table exceeds `maxChunkSize`, it is split at the nearest **newline boundary** before `maxChunkSize` (i.e., whole lines only). The split occurs on a line boundary, not mid-line. This is the only case where the `maxChunkSize` cap is enforced *within* an atomic segment type.

#### Fallback:
If the embedding model is unavailable or returns errors, fall back to fixed-size chunking for that document with a warning log.

### 5.2 Storage Schema

**`document_chunk` table additions:**

| Column | Type | Nullable | Default | Purpose |
|---|---|---|---|---|
| `hierarchy_level` | `VARCHAR(16)` | NOT NULL | `'section'` | `'section'` or `'sub_chunk'` |
| `parent_chunk_id` | `UUID` | YES | NULL | References parent section chunk UUID |
| `section_context` | `TEXT` | YES | NULL | First ~500 chars of parent section (headings + opening content) |

**Constraint changes:**
- `UNIQUE (document_id, chunk_index)` becomes `UNIQUE (document_id, chunk_index, hierarchy_level)`.
- **Index semantics (global, not per-parent):** `chunk_index` is a monotonically increasing integer **global to the document**, regardless of `hierarchy_level`. Section chunks get the first N indices, sub-chunks continue from there. This keeps `documentId + chunkIndex` as a stable unique identifier for traces and eval logging — existing code that identifies chunks by `(document_id, chunk_index)` continues to work provided it filters by `hierarchy_level` or expects collisions across levels (which the new constraint prevents).
- **Foreign key:** Add `FOREIGN KEY (parent_chunk_id) REFERENCES document_chunk(id) ON DELETE CASCADE`. Deleting a parent section (e.g., during re-upload) cascades to its sub-chunks. This matches the existing delete-before-recreate pattern in `KnowledgeBaseService.replaceDocumentChunks()`.
- **Index:** Add `CREATE INDEX idx_chunk_parent ON document_chunk(parent_chunk_id)` to support the parent-chunk lookup in `searchWithTrace()`.

**Embedding strategy (depends on section length):**
- **Short sections (< sectionMaxChars):** The single `section`-level chunk **is embedded** — it serves as both search unit and answer context. No sub-chunks exist for this section.
- **Long sections (≥ sectionMaxChars):** Only `sub_chunk`-level chunks are embedded. The `section`-level parent stores context but is **not embedded**, avoiding duplicate results.
- **Enforcement via `ChunkEmbeddingStatus`:** A new status `ChunkEmbeddingStatus.SKIPPED` is added. Long-section parent chunks are stored with `embedding_status = SKIPPED`. Short-section section chunks (and all sub-chunks) get `PENDING`. The existing `embedDocumentChunks()` method (which today embeds every chunk with `PENDING` status) continues to work unchanged — section-level rows marked `SKIPPED` are simply skipped by the embedding loop. No store method change is needed.
- **Existing `PENDING` / `EMBEDDED` / `FAILED` transitions are unchanged.** Only the new `SKIPPED` status is added, and only the long-section parent rows use it.

**Section chunk storage decision:**
A `section` chunk stores the section heading and leading content (up to `sectionMaxChars`, default 2000) for context purposes. The semantic chunker processes the **full** section text to produce sub-chunks; the section chunk content and sub-chunk content may overlap at the beginning of long sections.

**Short sections (< sectionMaxChars):** No sub-chunks are created. The single `section`-level chunk IS embedded and serves as both search unit and answer context.

**Long sections (≥ sectionMaxChars):** Sub-chunks are created from the full section text. The `section`-level chunk stores the first `sectionMaxChars` as context, but is **not embedded** — only sub-chunks are embedded for search. This avoids duplicate results: a query can't match both the section chunk and a sub-chunk for the same content.

**`section_context` is denormalized onto each sub-chunk** — it is stored directly in the `sub_chunk` row at chunking time, not fetched via a join at query time. This avoids a round-trip per result at retrieval. The storage cost is small (~few hundred chars per sub-chunk) and the query-path simplification is worthwhile.

### 5.3 Retrieval Changes

**`KnowledgeBaseService.searchWithTrace()` changes (rerank → dedup → assemble order):**

1. **Rerank** — hybrid scorer operates on individual chunk candidates (sub-chunks for long sections, section-level chunks for short sections). Same scoring as today. All candidates are scored before any filtering.
2. **Oversample & dedup** — Collect more candidates than `topK` (recall limit = `max(topK*2, 50)`). Deduplicate by `parent_chunk_id`: for each group of sub-chunks sharing a parent, keep only the highest-scoring one. Continue collecting and deduplicating until `topK` unique parent groups are assembled, or the candidate pool is exhausted.
3. **Assemble context** — For each result in the final topK:
   - If `sub_chunk` and `section_context` is set, assemble passage: `section_context + "\n---\n" + chunk.content`
   - If `section` (no sub-chunks within this section), return `chunk.content` directly

No embedding model changes needed.

### 5.4 Configuration

New properties in `application.properties`:

```properties
# Chunking strategy: fixed | semantic
agent.rag.chunking.strategy=semantic

# Semantic chunker parameters
agent.rag.chunking.semantic.min-chunk-size=200
agent.rag.chunking.semantic.max-chunk-size=1500
agent.rag.chunking.semantic.similarity-threshold=0.65
agent.rag.chunking.semantic.section-max-chars=2000

# Embedding model for chunk-time processing
# Defaults to the retrieval embedding model; can be overridden independently
agent.rag.chunking.embedding.model=${agent.model.embedding.model}
agent.rag.chunking.embedding.base-url=${agent.model.embedding.base-url}
```

Existing `fixed` behavior remains the default — switching to `semantic` is opt-in per deployment or per upload.

### 5.5 Ingestion Pipeline Integration

**`DocumentIngestionService` changes:**

In the `CHUNKING` stage:
1. Check `chunkingStrategy` (from request params or system default)
2. If `semantic`, route to `SemanticChunker.chunk()` instead of `DocumentChunker.chunk()`
3. `SemanticChunker` collaborates with `EmbeddingClientFactory` to get the chunking embedding client
4. After chunking, `KnowledgeBaseService.importDocument()` stores chunks with hierarchy metadata as before

**`KnowledgeBaseController` changes (three endpoints):**

All three ingestion endpoints accept an optional `chunkingStrategy` request parameter (`fixed` or `semantic`, defaulting to the system property `agent.rag.chunking.strategy`):

| Endpoint | Current Signature | Change |
|---|---|---|
| Multipart upload (`POST /{tenantId}/knowledge-bases/{kbId}/documents/upload`) | `uploadDocument(@RequestParam MultipartFile file, @RequestParam(defaultValue="") String title, @RequestParam(defaultValue="80") int overlap, @RequestParam(required=false) Integer chunkSize)` | Add `@RequestParam(defaultValue="#{systemProperties['agent.rag.chunking.strategy']}") String chunkingStrategy` |
| JSON import (`POST /{tenantId}/knowledge-bases/{kbId}/documents`) | `importDocumentKbFromJson(...)` — accepts JSON body with document content | Add `chunkingStrategy` field to the request body (if applicable) or as a `@RequestParam` |
| Reupload (`PUT /{tenantId}/knowledge-bases/{kbId}/documents/{documentId}/reupload`) | `reuploadDocument(@RequestParam MultipartFile file, @RequestParam(defaultValue="80") int overlap, @RequestParam(required=false) Integer chunkSize)` | Add same `chunkingStrategy` param |

The parameter propagates through `DocumentIngestionService.uploadAndIngest()` → `KnowledgeBaseService.importDocument()` → `DocumentChunker.chunk()` / `SemanticChunker.chunk()`.

**Frontend (optional, out of scope for v1):** The upload dialog in the React frontend can expose a chunking-strategy toggle in a follow-up. For v1, the system default applies.

### 5.6 New/Modified Files

| File | Action | Notes |
|---|---|---|
| `rag/domain/ChunkEmbeddingStatus.java` | Modify | Add `SKIPPED` enum value for non-embedded parent sections |
| `rag/domain/DocumentChunk.java` | Modify | Add `hierarchyLevel`, `parentChunkId`, `sectionContext` fields |
| `rag/service/SemanticChunker.java` | **New** | Core semantic chunking implementation |
| `rag/service/DocumentChunker.java` | Unchanged | Fixed-size strategy remains for backward compat |
| `rag/service/DocumentIngestionService.java` | Modify | Route to SemanticChunker based on strategy config |
| `rag/service/KnowledgeBaseService.java` | Modify | Context assembly in `searchWithTrace()` |
| `rag/model/EmbeddingClientFactory.java` | Modify | Add method to get chunking-dedicated embedding client if `agent.rag.chunking.embedding.model` differs from retrieval model |
| `rag/store/DocumentChunkStore.java` | Modify | Schema changes, parent context query |
| `rag/store/JdbcDocumentChunkStore.java` | Modify | Schema changes, parent context query in SQL |
| `rag/web/KnowledgeBaseController.java` | Modify | Accept `chunkingStrategy` parameter on upload endpoint |
| `rag/domain/DocumentImportResult.java` | Modify | Include hierarchy stats (section count, sub-chunk count) |
| `db/init/004_chunk_hierarchy.sql` | **New** | Schema migration: add hierarchy columns, FK, index, and `SKIPPED` enum |
| Resources / `application.properties` | Modify | New config properties |

## 6. Error Handling

| Failure | Behavior |
|---|---|
| Embedding model unavailable during chunking | Log warning, fall back to fixed-size chunking for that document |
| Section has 1 segment under minChunkSize | Emit it as a single chunk (never drop content) |
| Empty/malformed section | Skip chunking that section (document still ingests with other sections) |
| Very large section (>10k chars) | Split at `maxChunkSize` paragraph boundaries as hard cap |
| Re-upload of same file | Existing delete+recreate path unchanged |
| Ollama timeout during embedding | Retry once (2s timeout); fall back to fixed-size chunking on second failure |

## 7. Backward Compatibility

- Documents ingested with the old `fixed` strategy remain queryable — no migration needed
- The `fixed` strategy code path is untouched
- New `semantic` strategy is opt-in per upload, then per-system default
- API change: upload endpoint accepts new `chunkingStrategy` param (default: from system property)

## 8. Testing

### Unit Tests (`SemanticChunkerTests.java`)

| Test Case | Expected |
|---|---|
| Section with high coherence (similarity ≥ threshold) across segments | Single chunk ≤ maxChunkSize |
| Section with clear topic shift mid-way | Two chunks at the boundary |
| Section exceeding maxChunkSize | Split at nearest paragraph boundary |
| Single paragraph exceeding maxChunkSize | Fall back to sentence-level segmentation within that paragraph |
| Section shorter than minChunkSize | Merged into a single chunk |
| Conflict: similarity < threshold but accumulated size < minChunkSize | Merge (Rule 2 takes priority over Rule 3) |
| Code block spanning a natural topic boundary | Code block preserved intact in one chunk |
| Table embedded in prose | Table kept as atomic unit |
| Empty section text | Returns empty list |
| Embedding model failure | Fall back to fixed-size, logged |

### Integration Tests

- Upload a 50-page technical manual → verify chunk count, verify `section_context` is non-null on sub-chunks, verify embedding succeeds
- Search on semantically-chunked document → verify results carry parent context
- Re-upload the same document → verify new chunks replace old, no orphans

### Existing Tests

`DocumentChunkerTests`, `DocumentIngestionServiceTests`, and `DocumentTextExtractionServiceTests` must all pass unchanged.

## 9. Open Questions / Future Work

- **Similarity threshold tuning**: The default 0.65 should be validated against real SOPs/manuals. Could become a per-tenant config or auto-tune from document stats.
- **Hybrid chunking**: Could eventually use LLM-based boundary detection for the hardest cases (dense legal prose, highly interleaved topics), with semantic chunking as the default fast path.
- **Cross-section merging**: Two consecutive very short sections could theoretically be merged into one chunk. Not in scope now but a natural extension.
- **Chunk-level summaries**: LLM-generated chunk summaries as additional search signal (proven to improve retrieval in several studies). Not in scope now.
