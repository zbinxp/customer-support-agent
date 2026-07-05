# KB Document Reupload Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add "re-upload to overwrite" feature for existing KB documents — users can select a document in the KB list, upload a new file, and the system replaces old chunks/embeddings with new ones.

**Architecture:** Backend-first: new Store interface methods → new Service method (`reuploadAndIngest`) → new Controller endpoint. Frontend adds an inline "Update" button on document list rows that switches the upload form to "overwrite" mode. The upload reuses existing text extraction, chunking, and embedding logic.

**Tech Stack:** Spring Boot 3 / Java 21, PostgreSQL pgvector, React 19 / TypeScript, TanStack Query

---

### Task 1: Add `deleteByDocumentId()` to `DocumentChunkStore`

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/store/DocumentChunkStore.java`
- Modify: `src/main/java/com/example/agentbackend/rag/store/JdbcDocumentChunkStore.java`

- [ ] **Step 1: Add interface method**

To `DocumentChunkStore.java`, add after the existing methods:

```java
void deleteByDocumentId(UUID documentId);
```

- [ ] **Step 2: Add JDBC implementation**

To `JdbcDocumentChunkStore.java`, add after `findByDocumentId()`:

```java
@Override
public void deleteByDocumentId(UUID documentId) {
    jdbcTemplate.update("DELETE FROM document_chunk WHERE document_id = ?", documentId);
}
```

- [ ] **Step 3: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/store/DocumentChunkStore.java src/main/java/com/example/agentbackend/rag/store/JdbcDocumentChunkStore.java
git commit -m "feat: add deleteByDocumentId to DocumentChunkStore"
```

---

### Task 2: Add `findByDocumentId()` to `DocumentIngestionStore`

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/store/DocumentIngestionStore.java`
- Modify: `src/main/java/com/example/agentbackend/rag/store/JdbcDocumentIngestionStore.java`

- [ ] **Step 1: Add interface method**

To `DocumentIngestionStore.java`, add after `findByKnowledgeBaseId()`:

```java
List<DocumentIngestion> findByDocumentId(UUID documentId);
```

- [ ] **Step 2: Add JDBC implementation**

To `JdbcDocumentIngestionStore.java`, add after `findByKnowledgeBaseId()`:

```java
@Override
public List<DocumentIngestion> findByDocumentId(UUID documentId) {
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
git commit -m "feat: add findByDocumentId to DocumentIngestionStore"
```

---

### Task 3: Add `deleteDocumentChunks()` to `KnowledgeBaseService`

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java`

- [ ] **Step 1: Add deleteDocumentChunks method**

Add to `KnowledgeBaseService`, after `importDocument()` (before `replaceDocumentChunks` if doing both):

```java
public void deleteDocumentChunks(UUID documentId) {
    chunkStore.deleteByDocumentId(documentId);
}
```

- [ ] **Step 2: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java
git commit -m "feat: add deleteDocumentChunks to KnowledgeBaseService"
```

---

### Task 4: Add `replaceDocumentChunks()` to `KnowledgeBaseService`

This method:
1. Chunks new content under the **existing** document ID
2. Saves new chunks (does NOT delete old chunks — that happens later after embedding in `reuploadAndIngest()`)
3. Updates document status to CHUNKED and replaces document metadata

**Note:** Old chunks are NOT deleted here to preserve the spec's "create-first-then-delete" guarantee. If this method fails, old data remains intact.

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/service/KnowledgeBaseService.java`

- [ ] **Step 1: Add replaceDocumentChunks method**

Add to `KnowledgeBaseService`, after `deleteDocumentChunks()`:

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
    // Chunk new content (old chunks still exist at this point — preserving spec safety)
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
            documentMetadata,  // receives user metadata + ingestion info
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

This is the core service method. It follows the spec's "create-first-then-delete" order:

1. Validates the document exists, finds old storagePath for later cleanup
2. Creates a new ingestion record
3. Stores the new file, extracts text
4. Chunks + saves new chunks via `KnowledgeBaseService.replaceDocumentChunks()` (old data still intact)
5. Auto-embeds new chunks
6. **Only after embedding succeeds:** deletes old chunks + old file from disk
7. Updates document metadata (if provided), marks ingestion READY

`DocumentIngestionService` already has the needed dependencies — no new injections needed.

**Files:**
- Modify: `src/main/java/com/example/agentbackend/rag/service/DocumentIngestionService.java`

- [ ] **Step 1: Add `reuploadAndIngest()` method**

Add to `DocumentIngestionService` after `uploadAndIngest()`:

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

    // Find old storage path for later cleanup
    List<DocumentIngestion> oldIngestions = ingestionStore.findByDocumentId(documentId);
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

        // Save new chunks (old chunks still intact — spec safety guarantee)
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
            // No embedding needed — clean up old data now
            knowledgeBaseService.deleteDocumentChunks(documentId);
            deleteOldFile(oldStoragePath);
            DocumentIngestion ready = readyIngestion(ingestion, imported.chunks().size(), 0);
            return new DocumentIngestionResult(ready, imported.document(), imported.chunks());
        }

        // Auto-embed (if this fails, old chunks still exist — spec safety)
        ingestion = updateState(ingestion, DocumentIngestionStatus.EMBEDDING, DocumentIngestionStage.EMBED, null, null);
        EmbeddingJobResult embedding = knowledgeBaseService.embedDocumentChunks(documentId);

        // Embedding succeeded — safe to delete old data now
        knowledgeBaseService.deleteDocumentChunks(documentId);
        deleteOldFile(oldStoragePath);

        DocumentIngestion ready = readyIngestion(ingestion, imported.chunks().size(), embedding.embeddedChunks());
        return new DocumentIngestionResult(ready, imported.document(), imported.chunks());

    } catch (RuntimeException exception) {
        // Clean up new file on failure to avoid orphan files on disk
        if (storedFile != null) {
            try {
                java.nio.file.Files.deleteIfExists(storedFile.path());
            } catch (java.io.IOException ignored) {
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

Add to `KnowledgeBaseController`, after `uploadDocument()`:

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
            knowledgeBaseId,
            documentId,
            tenantId,
            file,
            chunkSize == null ? DocumentChunker.DEFAULT_CHUNK_SIZE : chunkSize,
            overlap == null ? DocumentChunker.DEFAULT_OVERLAP : overlap,
            autoEmbed,
            parseMetadata(metadataJson)
    );
}
```

- [ ] **Step 2: Inject DocumentChunker reference for DEFAULT_CHUNK_SIZE**

The controller already uses `DocumentChunker.DEFAULT_CHUNK_SIZE` in `uploadDocument()`. No extra import needed.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/com/example/agentbackend/rag/web/KnowledgeBaseController.java
git commit -m "feat: add reupload endpoint to KnowledgeBaseController"
```

---

### Task 7: Frontend — Add `reuploadKnowledgeDocument()` to API client

**Files:**
- Modify: `frontend/src/api.ts`

- [ ] **Step 1: Add the function**

Add to `frontend/src/api.ts`, after `uploadKnowledgeDocument()`:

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

- [ ] **Step 1: Add state and import**

In `KnowledgeBasePage` component, add state:

```typescript
const [reuploadDocumentId, setReuploadDocumentId] = useState('');
```

- [ ] **Step 2: Add "Update" button to DocumentList rows**

In the `DocumentList` component (around line 1183, after the StatusBadge), add:

```tsx
<button
  className="compactButton"
  onClick={(e) => {
    e.stopPropagation();
    onStartUpdate(document.id);
  }}
  title="Upload new file to replace this document"
>
  Update
</button>
```

Add `onStartUpdate` to `DocumentList` props type.

- [ ] **Step 3: Wire up reupload flow in DocumentsTab**

In `DocumentsTab`, when `reuploadDocumentId` is set:
- Change the form section title to "Overwrite: {documentTitle}"
- Change the submit button text to "Upload & Overwrite"
- On submit, call `reuploadKnowledgeDocument()` instead of `uploadKnowledgeDocument()`
- Add a Cancel button to reset `reuploadDocumentId`

- [ ] **Step 4: Commit**

```bash
git add frontend/src/App.tsx
git commit -m "feat: add reupload UI to KnowledgeBasePage"
```

---

### Task 9: Write tests for reupload flow

**Files:**
- Modify: `src/test/java/com/example/agentbackend/rag/service/DocumentIngestionServiceTests.java`

- [ ] **Step 1: Write test for text document reupload**

Add to `DocumentIngestionServiceTests.java`:

```java
@Test
void reuploadTextDocumentReplacesChunks() {
    // Create KB
    KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
            "tenant-reupload", "Reupload KB", "Testing reupload", Map.of());
    
    // First upload
    MockMultipartFile file1 = new MockMultipartFile(
            "file", "policy-v1.md", "text/markdown",
            "## Version 1\nOriginal policy content for customer returns.".getBytes());
    DocumentIngestionResult first = ingestionService.uploadAndIngest(
            knowledgeBase.id(), "tenant-reupload", "Return Policy", file1,
            40, 5, true, Map.of("version", "1"));
    
    UUID docId = first.document().id();
    assertThat(first.chunks()).isNotEmpty();
    int originalChunkCount = first.chunks().size();
    
    // Reupload
    MockMultipartFile file2 = new MockMultipartFile(
            "file", "policy-v2.md", "text/markdown",
            "## Version 2\nUpdated return policy.\n\n## New Section\nExtended coverage.".getBytes());
    DocumentIngestionResult reuploaded = ingestionService.reuploadAndIngest(
            knowledgeBase.id(), docId, "tenant-reupload", file2,
            40, 5, true, Map.of("version", "2"));
    
    assertThat(reuploaded.ingestion().status()).isEqualTo(DocumentIngestionStatus.READY);
    assertThat(reuploaded.ingestion().documentId()).isEqualTo(docId);
    assertThat(reuploaded.document().id()).isEqualTo(docId);
    assertThat(reuploaded.chunks()).isNotEmpty();
    
    // Verify old chunks are gone and new chunks are different
    List<DocumentChunk> allChunks = knowledgeBaseService.listChunks(docId);
    assertThat(allChunks).hasSize(reuploaded.chunks().size());
    assertThat(allChunks)
            .extracting(DocumentChunk::content)
            .anyMatch(content -> content.contains("Version 2"));
}
```

- [ ] **Step 2: Run test**

Run: `./mvnw test -pl . -Dtest=DocumentIngestionServiceTests#reuploadTextDocumentReplacesChunks -Dspring.profiles.active=test`

Expected: PASS

- [ ] **Step 3: Commit**

```bash
git add src/test/java/com/example/agentbackend/rag/service/DocumentIngestionServiceTests.java
git commit -m "test: add reupload integration test"
```

---

### Task 10: Build and verify end-to-end

- [ ] **Step 1: Build the backend**

Run: `./mvnw compile -q`
Expected: BUILD SUCCESS

- [ ] **Step 2: Run all tests**

Run: `./mvnw test`
Expected: All tests pass (including existing ones)

- [ ] **Step 3: Final commit of any build/test fixes**

```bash
git add -A
git commit -m "chore: fix build issues from reupload implementation"
```
