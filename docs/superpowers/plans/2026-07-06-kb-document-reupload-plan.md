# KB Document Reupload Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add "re-upload to overwrite" feature for existing KB documents — users select a document, upload a new file, and the system replaces old chunks/embeddings with new content.

**Architecture:** Backend-first: new Store methods → new Service method (`reuploadAndIngest`) → new Controller endpoint. Frontend adds inline "Update" button on document list rows. Upload reuses existing text extraction, chunking, and embedding logic with a "create-then-delete" strategy for safety.

**Tech Stack:** Spring Boot 3 / Java 21, PostgreSQL pgvector, React 19 / TypeScript, TanStack Query

**Spec deviation note:** Spec lists `deleteByDocumentId()` on `DocumentChunkStore` — plan uses `deleteAllById()` instead (required for "create-then-delete" safety: old chunks must be deleted by their captured IDs, not by documentId, to avoid wiping newly created chunks).

---

### Task 1: Add `deleteAllById()` to `DocumentChunkStore`

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/store/DocumentChunkStore.java`
- Modify: `src/main/java/com/example/agentbackend/rag/store/JdbcDocumentChunkStore.java`

- [ ] **Step 1: Add interface method**

To `DocumentChunkStore.java`, add after existing methods:

```java
void deleteAllById(List<UUID> ids);
```

- [ ] **Step 2: Add JDBC implementation**

To `JdbcDocumentChunkStore.java`:

```java
@Override
public void deleteAllById(List<UUID> ids) {
    if (ids == null || ids.isEmpty()) {
        return;
    }
    String placeholders = ids.stream().map(id -> "?").collect(java.util.stream.Collectors.joining(","));
    jdbcTemplate.update("DELETE FROM document_chunk WHERE id IN (" + placeholders + ")", ids.toArray());
}
```

- [ ] **Step 3: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/store/DocumentChunkStore.java src/main/java/com/example/agentbackend/rag/store/JdbcDocumentChunkStore.java
git commit -m "feat: add deleteAllById to DocumentChunkStore"
```

---

### Task 1.5: Add `delete()` to `DocumentFileStorage`

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/service/DocumentFileStorage.java`

- [ ] **Step 1: Add delete method**

Add to `DocumentFileStorage`, after `store()`:

```java
public void delete(StoredDocumentFile storedFile) {
    if (storedFile == null) {
        return;
    }
    try {
        java.nio.file.Files.deleteIfExists(storedFile.path());
    } catch (java.io.IOException exception) {
        throw new IllegalArgumentException(
                "Unable to delete stored file: " + exception.getMessage(), exception);
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/service/DocumentFileStorage.java
git commit -m "feat: add delete method to DocumentFileStorage"
```

---

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/store/DocumentIngestionStore.java`
- Modify: `src/main/java/com/example/agentbackend/rag/store/JdbcDocumentIngestionStore.java`

- [ ] **Step 1: Add interface method**

To `DocumentIngestionStore.java`, add after `findByKnowledgeBaseId()`:

```java
List<DocumentIngestion> findReadyByDocumentId(UUID documentId);
```

- [ ] **Step 2: Add JDBC implementation**

To `JdbcDocumentIngestionStore.java`:

```java
@Override
public List<DocumentIngestion> findReadyByDocumentId(UUID documentId) {
    return jdbcTemplate.query("""
                    SELECT id, tenant_id, knowledge_base_id, document_id, original_file_name,
                           content_type, file_size, sha256, storage_path, source_type, status,
                           current_stage, error_message, error_stage, chunk_count,
                           embedded_chunk_count, metadata_json::text AS metadata_json,
                           created_at, updated_at, completed_at
                    FROM document_ingestion
                    WHERE document_id = ?
                      AND status = 'READY'
                    ORDER BY created_at DESC
                    """,
            (rs, rowNum) -> row(rs),
            documentId
    );
}
```

- [ ] **Step 3: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/store/DocumentIngestionStore.java src/main/java/com/example/agentbackend/rag/store/JdbcDocumentIngestionStore.java
git commit -m "feat: add findReadyByDocumentId to DocumentIngestionStore"
```

---

### Task 3: Add `deleteChunksByIds()` to `KnowledgeBaseService`

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java`

- [ ] **Step 1: Add deleteChunksByIds method**

Add to `KnowledgeBaseService`, after `listChunks()`:

```java
public void deleteChunksByIds(List<UUID> chunkIds) {
    chunkStore.deleteAllById(chunkIds);
}
```

- [ ] **Step 2: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java
git commit -m "feat: add deleteChunksByIds to KnowledgeBaseService"
```

---

### Task 4: Add `replaceDocumentChunks()` to `KnowledgeBaseService`

This method chunks new content and saves under an **existing** document ID (unlike `importDocument()` which creates a new document). It does NOT delete old chunks — that happens later in `reuploadAndIngest()` after embedding to preserve the "create-then-delete" guarantee.

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java`

- [ ] **Step 1: Add replaceDocumentChunks method**

Add to `KnowledgeBaseService`, after `deleteChunksByIds()`:

```java
public DocumentImportResult replaceDocumentChunks(
        UUID knowledgeBaseId,
        UUID documentId,
        String tenantId,
        DocumentSourceType sourceType,
        String sourceUri,
        String content,
        int chunkSize,
        int overlap,
        Map<String, Object> documentMetadata
) {
    // Chunk new content (old chunks still exist — spec safety)
    List<DocumentChunker.ChunkDraft> drafts = documentChunker.chunk(content, chunkSize, overlap);
    List<DocumentChunk> chunks = new java.util.ArrayList<>();
    Instant now = Instant.now();
    for (int i = 0; i < drafts.size(); i++) {
        DocumentChunker.ChunkDraft draft = drafts.get(i);
        chunks.add(new DocumentChunk(
                UUID.randomUUID(),
                knowledgeBaseId,
                documentId,
                tenantId,
                i,
                draft.sectionTitle(),
                draft.content(),
                draft.tokenCount(),
                null,
                ChunkEmbeddingStatus.PENDING,
                List.of(),
                0,
                Map.of(
                        "sourceType", sourceType.name(),
                        "sourceUri", sourceUri == null ? "" : sourceUri
                ),
                now
        ));
    }
    chunkStore.saveAll(chunks);

    // Update document metadata and status
    KnowledgeDocument existing = documentStore.findById(documentId)
            .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));
    KnowledgeDocument updated = new KnowledgeDocument(
            existing.id(),
            existing.knowledgeBaseId(),
            existing.tenantId(),
            existing.title(),
            existing.sourceType(),
            existing.sourceUri(),
            DocumentStatus.CHUNKED,
            documentMetadata,  // user metadata + ingestion info
            existing.createdAt(),
            Instant.now()
    );
    documentStore.save(updated);
    return new DocumentImportResult(updated, chunks);
}
```

- [ ] **Step 2: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java
git commit -m "feat: add replaceDocumentChunks to KnowledgeBaseService"
```

---

### Task 5: Implement `reuploadAndIngest()` in `DocumentIngestionService`

Core service method. "Create-then-delete" order:
1. Validate document, find old storagePath
2. Capture old chunk IDs (before new chunks overwrite)
3. Create ingestion record → store file → extract text
4. Chunk + save new chunks (old chunks + old file still intact)
5. Auto-embed (if fails, old data is untouched)
6. **After embed succeeds:** delete old chunks by captured IDs, delete old file
7. Mark ingestion READY

`DocumentIngestionService` already has needed dependencies — no new injections.

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/service/DocumentIngestionService.java`

- [ ] **Step 1: Add `reuploadAndIngest()` method**

Add after `uploadAndIngest()`:

```java
public DocumentIngestionResult reuploadAndIngest(
        UUID knowledgeBaseId,
        UUID documentId,
        String tenantId,
        MultipartFile file,
        int chunkSize,
        int overlap,
        boolean autoEmbed,
        Map<String, Object> metadata
) {
    // Validate document exists and belongs to this KB
    KnowledgeDocument existingDocument = knowledgeBaseService.listDocuments(knowledgeBaseId).stream()
            .filter(doc -> doc.id().equals(documentId))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));

    // Capture old chunk IDs and storage path BEFORE anything changes
    List<UUID> oldChunkIds = knowledgeBaseService.listChunks(documentId).stream()
            .map(DocumentChunk::id)
            .toList();
    List<DocumentIngestion> oldIngestions = ingestionStore.findReadyByDocumentId(documentId);
    String oldStoragePath = oldIngestions.stream()
            .filter(ingestion -> !ingestion.storagePath().isBlank())
            .findFirst()
            .map(DocumentIngestion::storagePath)
            .orElse("");

    // Create new ingestion record
    UUID ingestionId = UUID.randomUUID();
    Instant now = Instant.now();
    DocumentIngestion ingestion = newIngestion(
            ingestionId, tenantId, knowledgeBaseId, documentId,
            file == null ? "document" : file.getOriginalFilename(),
            file == null ? null : file.getContentType(),
            file == null ? 0 : file.getSize(), "", "",
            DocumentSourceType.TEXT,
            DocumentIngestionStatus.UPLOADING, DocumentIngestionStage.UPLOAD,
            null, null, 0, 0,
            metadata == null ? Map.of() : Map.copyOf(metadata),
            now, now, null
    );
    ingestionStore.save(ingestion);

    StoredDocumentFile storedFile = null;
    try {
        // Store file
        storedFile = fileStorage.store(tenantId, knowledgeBaseId, ingestionId, file);
        ingestion = updateState(ingestion, DocumentIngestionStatus.UPLOADED, DocumentIngestionStage.UPLOAD, null, null);

        // Extract text
        if (!textExtractionService.supports(storedFile)) {
            throw new IllegalArgumentException("Unsupported file type. Supported: pdf, docx, md, txt.");
        }
        ingestion = updateState(ingestion, DocumentIngestionStatus.PARSING, DocumentIngestionStage.PARSE, null, null);
        ExtractedDocumentText extracted = textExtractionService.extract(storedFile);
        String content = extracted.text() == null ? "" : extracted.text().trim();
        if (content.isBlank()) {
            throw new IllegalArgumentException("No extractable text found in uploaded document");
        }

        // Save new chunks (old chunks + old file still intact — spec safety)
        ingestion = updateState(ingestion, DocumentIngestionStatus.CHUNKING, DocumentIngestionStage.CHUNK, null, null);
        Map<String, Object> effectiveMetadata = (metadata != null && !metadata.isEmpty())
                ? metadata
                : existingDocument.metadata();
        Map<String, Object> chunkMetadata = documentMetadata(effectiveMetadata, ingestion.id(), storedFile, content);
        DocumentImportResult imported = knowledgeBaseService.replaceDocumentChunks(
                knowledgeBaseId, documentId, tenantId,
                extracted.sourceType(), storedFile.storageUri(),
                content, chunkSize, overlap, chunkMetadata
        );

        if (!autoEmbed) {
            // No embedding — delete OLD chunks by captured IDs, keep new ones
            knowledgeBaseService.deleteChunksByIds(oldChunkIds);
            deleteOldFile(oldStoragePath);
            DocumentIngestion ready = readyIngestion(ingestion, imported.chunks().size(), 0);
            return new DocumentIngestionResult(ready, imported.document(), imported.chunks());
        }

        // Auto-embed (if this fails, old data is untouched — spec safety)
        ingestion = updateState(ingestion, DocumentIngestionStatus.EMBEDDING, DocumentIngestionStage.EMBED, null, null);
        EmbeddingJobResult embedding = knowledgeBaseService.embedDocumentChunks(documentId);

        // Embedding succeeded — delete OLD chunks by captured IDs, keep new ones
        knowledgeBaseService.deleteChunksByIds(oldChunkIds);
        deleteOldFile(oldStoragePath);

        DocumentIngestion ready = readyIngestion(ingestion, imported.chunks().size(), embedding.embeddedChunks());
        return new DocumentIngestionResult(ready, imported.document(), imported.chunks());

    } catch (RuntimeException exception) {
        // Clean up new file on failure (uses DocumentFileStorage for abstraction)
        if (storedFile != null) {
            try {
                fileStorage.delete(storedFile);
            } catch (RuntimeException ignored) {
                // non-critical: best-effort cleanup
            }
        }
        DocumentIngestion failed = failedIngestion(
                ingestion, ingestion.currentStage(), exception.getMessage(),
                ingestion.chunkCount(), ingestion.embeddedChunkCount()
        );
        return new DocumentIngestionResult(failed, null, List.of());
    }
}
```

- [ ] **Step 2: Add private helper for old-file deletion**

Add to `DocumentIngestionService`:

```java
private void deleteOldFile(String storagePath) {
    if (storagePath == null || storagePath.isBlank()) {
        return;
    }
    try {
        java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(storagePath));
    } catch (java.io.IOException ignored) {
        // non-critical: best-effort cleanup
    }
}
```

- [ ] **Step 3: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/service/DocumentIngestionService.java
git commit -m "feat: implement reuploadAndIngest service method"
```

---

### Task 6: Add Controller Endpoint

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/web/KnowledgeBaseController.java`

- [ ] **Step 1: Add reupload endpoint**

Add after `uploadDocument()`:

```java
@PostMapping(value = "/{knowledgeBaseId}/documents/{documentId}/reupload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
public DocumentIngestionResult reuploadDocument(
        @PathVariable UUID knowledgeBaseId,
        @PathVariable UUID documentId,
        @RequestParam String tenantId,
        @RequestParam MultipartFile file,
        @RequestParam(required = false) Integer chunkSize,
        @RequestParam(required = false) Integer overlap,
        @RequestParam(defaultValue = "true") boolean autoEmbed,
        @RequestParam(required = false) String metadataJson
) {
    return documentIngestionService.reuploadAndIngest(
            knowledgeBaseId, documentId, tenantId, file,
            chunkSize == null ? DocumentChunker.DEFAULT_CHUNK_SIZE : chunkSize,
            overlap == null ? DocumentChunker.DEFAULT_OVERLAP : overlap,
            autoEmbed,
            parseMetadata(metadataJson)
    );
}
```

- [ ] **Step 2: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/web/KnowledgeBaseController.java
git commit -m "feat: add reupload endpoint to KnowledgeBaseController"
```

---

### Task 7: Frontend — Add `reuploadKnowledgeDocument()` to API client

**Files:**
- Modify: `frontend/src/api.ts`

- [ ] **Step 1: Add the function**

Add after `uploadKnowledgeDocument()`:

```typescript
export async function reuploadKnowledgeDocument(
  knowledgeBaseId: string,
  documentId: string,
  input: {
    tenantId: string;
    file: File;
    chunkSize?: number;
    overlap?: number;
    metadataJson?: string;
    autoEmbed?: boolean;
  }
): Promise<DocumentIngestionResult> {
  const formData = new FormData();
  formData.append('tenantId', input.tenantId);
  formData.append('file', input.file);
  if (input.chunkSize !== undefined) formData.append('chunkSize', String(input.chunkSize));
  if (input.overlap !== undefined) formData.append('overlap', String(input.overlap));
  if (input.metadataJson?.trim()) formData.append('metadataJson', input.metadataJson);
  formData.append('autoEmbed', String(input.autoEmbed ?? true));

  const response = await http.post<DocumentIngestionResult>(
    `/api/knowledge-bases/${knowledgeBaseId}/documents/${documentId}/reupload`,
    formData
  );
  return response.data;
}
```

- [ ] **Step 2: Commit**

```bash
git add frontend/src/api.ts
git commit -m "feat: add reuploadKnowledgeDocument API function"
```

---

### Task 8: Frontend — Add reupload UI to KnowledgeBasePage

**Files:**
- Modify: `frontend/src/App.tsx`

- [ ] **Step 1: Add state**

In `KnowledgeBasePage` component, add:

```typescript
const [reuploadDocumentId, setReuploadDocumentId] = useState('');
```

- [ ] **Step 2: Add "Update" button to DocumentList rows**

Add an `onStartUpdate` prop to `DocumentList`. In each row, after the StatusBadge:

```tsx
<button
  className="compactButton"
  onClick={(e) => { e.stopPropagation(); onStartUpdate(document.id); }}
  title="Upload new file to replace this document"
>
  Update
</button>
```

- [ ] **Step 3: Wire reupload in DocumentsTab**

When `reuploadDocumentId` is set:
- Form title changes to "Overwrite: {documentTitle}"
- Submit button changes to "Upload & Overwrite"
- On submit, call `reuploadKnowledgeDocument()` instead of `uploadKnowledgeDocument()`
- Cancel button resets `reuploadDocumentId` to ''
- On success, refresh documents, ingestions, and chunks

- [ ] **Step 4: Commit**

```bash
git add frontend/src/App.tsx
git commit -m "feat: add reupload UI to KnowledgeBasePage"
```

---

### Task 9: Write integration test

**Files:**
- Modify: `src/test/java/com/example/agentbackend/rag/service/DocumentIngestionServiceTests.java`

- [ ] **Step 1: Add test for text document reupload**

```java
@Test
void reuploadTextDocumentReplacesChunks() {
    KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
            "tenant-reupload", "Reupload KB", "Testing reupload", Map.of());

    MockMultipartFile file1 = new MockMultipartFile(
            "file", "policy-v1.md", "text/markdown",
            "## Version 1\nOriginal policy content.".getBytes());
    DocumentIngestionResult first = ingestionService.uploadAndIngest(
            knowledgeBase.id(), "tenant-reupload", "Return Policy", file1,
            40, 5, true, Map.of("version", "1"));

    UUID docId = first.document().id();
    assertThat(first.chunks()).isNotEmpty();

    MockMultipartFile file2 = new MockMultipartFile(
            "file", "policy-v2.md", "text/markdown",
            "## Version 2\nUpdated policy.\n\n## New Section\nExtended coverage.".getBytes());
    DocumentIngestionResult reuploaded = ingestionService.reuploadAndIngest(
            knowledgeBase.id(), docId, "tenant-reupload", file2,
            40, 5, true, Map.of("version", "2"));

    assertThat(reuploaded.ingestion().status()).isEqualTo(DocumentIngestionStatus.READY);
    assertThat(reuploaded.ingestion().documentId()).isEqualTo(docId);
    assertThat(reuploaded.document().id()).isEqualTo(docId);
    assertThat(reuploaded.chunks()).isNotEmpty();

    // Verify old chunks are replaced by new ones
    List<DocumentChunk> allChunks = knowledgeBaseService.listChunks(docId);
    assertThat(allChunks).hasSize(reuploaded.chunks().size());
    assertThat(allChunks)
            .extracting(DocumentChunk::content)
            .anyMatch(content -> content.contains("Version 2"));
    assertThat(allChunks)
            .extracting(DocumentChunk::content)
            .noneMatch(content -> content.contains("Version 1"));
}
```

- [ ] **Step 2: Run test**

```bash
./mvnw test -pl . -Dtest=DocumentIngestionServiceTests#reuploadTextDocumentReplacesChunks -Dspring.profiles.active=test
```

Expected: PASS

- [ ] **Step 3: Commit**

```bash
git add src/test/java/com/example/agentbackend/rag/service/DocumentIngestionServiceTests.java
git commit -m "test: add reupload integration test"
```

---

### Task 10: Build and verify end-to-end

- [ ] **Step 1: Build backend**

```bash
./mvnw compile -q
```

Expected: BUILD SUCCESS

- [ ] **Step 2: Run all tests**

```bash
./mvnw test
```

Expected: All tests pass

- [ ] **Step 3: Final commit of any build/test fixes**

```bash
git add -A && git commit -m "chore: fix build issues from reupload implementation"
```
