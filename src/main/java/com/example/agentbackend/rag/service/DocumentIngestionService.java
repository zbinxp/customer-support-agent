package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentIngestion;
import com.example.agentbackend.rag.domain.DocumentIngestionStage;
import com.example.agentbackend.rag.domain.DocumentIngestionStatus;
import com.example.agentbackend.rag.domain.DocumentChunk;
import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.domain.KnowledgeDocument;
import com.example.agentbackend.rag.store.DocumentIngestionStore;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class DocumentIngestionService {

    private final DocumentFileStorage fileStorage;
    private final DocumentTextExtractionService textExtractionService;
    private final KnowledgeBaseService knowledgeBaseService;
    private final DocumentIngestionStore ingestionStore;

    public DocumentIngestionService(
            DocumentFileStorage fileStorage,
            DocumentTextExtractionService textExtractionService,
            KnowledgeBaseService knowledgeBaseService,
            DocumentIngestionStore ingestionStore
    ) {
        this.fileStorage = fileStorage;
        this.textExtractionService = textExtractionService;
        this.knowledgeBaseService = knowledgeBaseService;
        this.ingestionStore = ingestionStore;
    }

    public DocumentIngestionResult uploadAndIngest(
            UUID knowledgeBaseId,
            String tenantId,
            String title,
            MultipartFile file,
            int chunkSize,
            int overlap,
            String chunkingStrategy,
            boolean autoEmbed,
            Map<String, Object> metadata
    ) {
        UUID ingestionId = UUID.randomUUID();
        Instant now = Instant.now();
        StoredDocumentFile storedFile;
        try {
            storedFile = fileStorage.store(tenantId, knowledgeBaseId, ingestionId, file);
        } catch (RuntimeException exception) {
            DocumentIngestion failed = newIngestion(
                    ingestionId,
                    tenantId,
                    knowledgeBaseId,
                    null,
                    file == null ? "unknown" : file.getOriginalFilename(),
                    file == null ? null : file.getContentType(),
                    file == null ? 0 : file.getSize(),
                    "",
                    "",
                    DocumentSourceType.TEXT,
                    DocumentIngestionStatus.FAILED,
                    DocumentIngestionStage.UPLOAD,
                    exception.getMessage(),
                    DocumentIngestionStage.UPLOAD,
                    0,
                    0,
                    metadata,
                    now,
                    Instant.now(),
                    Instant.now()
            );
            ingestionStore.save(failed);
            return new DocumentIngestionResult(failed, null, List.of());
        }

        DocumentIngestion ingestion = newIngestion(
                ingestionId,
                tenantId,
                knowledgeBaseId,
                null,
                storedFile.originalFileName(),
                storedFile.contentType(),
                storedFile.fileSize(),
                storedFile.sha256(),
                storedFile.path().toString(),
                sourceTypeFromName(storedFile.originalFileName()),
                DocumentIngestionStatus.UPLOADED,
                DocumentIngestionStage.UPLOAD,
                null,
                null,
                0,
                0,
                metadata,
                now,
                now,
                null
        );
        ingestionStore.save(ingestion);

        try {
            if (!textExtractionService.supports(storedFile)) {
                DocumentIngestion failed = failedIngestion(
                        ingestion,
                        DocumentIngestionStage.UPLOAD,
                        "Unsupported file type. Supported: pdf, docx, md, txt.",
                        0,
                        0
                );
                return new DocumentIngestionResult(failed, null, List.of());
            }

            ingestion = updateState(ingestion, DocumentIngestionStatus.PARSING, DocumentIngestionStage.PARSE, null, null);
            ExtractedDocumentText extracted = textExtractionService.extract(storedFile);
            String content = extracted.text() == null ? "" : extracted.text().trim();
            if (content.isBlank()) {
                throw new IllegalArgumentException("No extractable text found in uploaded document");
            }

            ingestion = updateState(ingestion, DocumentIngestionStatus.CHUNKING, DocumentIngestionStage.CHUNK, null, null);
            Map<String, Object> documentMetadata = documentMetadata(metadata, ingestion.id(), storedFile, content);
            DocumentImportResult imported = knowledgeBaseService.importDocument(
                    knowledgeBaseId,
                    tenantId,
                    title,
                    extracted.sourceType(),
                    storedFile.storageUri(),
                    content,
                    chunkSize,
                    overlap,
                    documentMetadata,
                    chunkingStrategy
            );
            ingestion = newIngestion(
                    ingestion.id(),
                    ingestion.tenantId(),
                    ingestion.knowledgeBaseId(),
                    imported.document().id(),
                    ingestion.originalFileName(),
                    ingestion.contentType(),
                    ingestion.fileSize(),
                    ingestion.sha256(),
                    ingestion.storagePath(),
                    extracted.sourceType(),
                    DocumentIngestionStatus.CHUNKING,
                    DocumentIngestionStage.CHUNK,
                    null,
                    null,
                    imported.chunks().size(),
                    0,
                    ingestion.metadata(),
                    ingestion.createdAt(),
                    Instant.now(),
                    null
            );
            ingestionStore.save(ingestion);

            if (!autoEmbed) {
                DocumentIngestion ready = readyIngestion(ingestion, imported.chunks().size(), 0);
                return new DocumentIngestionResult(ready, imported.document(), imported.chunks());
            }

            ingestion = updateState(ingestion, DocumentIngestionStatus.EMBEDDING, DocumentIngestionStage.EMBED, null, null);
            try {
                EmbeddingJobResult embedding = knowledgeBaseService.embedDocumentChunks(imported.document().id());
                DocumentIngestion ready = readyIngestion(ingestion, imported.chunks().size(), embedding.embeddedChunks());
                return new DocumentIngestionResult(
                        ready,
                        knowledgeBaseService.listDocuments(knowledgeBaseId).stream()
                                .filter(document -> document.id().equals(imported.document().id()))
                                .findFirst()
                                .orElse(imported.document()),
                        knowledgeBaseService.listChunks(imported.document().id())
                );
            } catch (RuntimeException exception) {
                DocumentIngestion failed = failedIngestion(
                        ingestion,
                        DocumentIngestionStage.EMBED,
                        exception.getMessage(),
                        imported.chunks().size(),
                        0
                );
                return new DocumentIngestionResult(failed, imported.document(), imported.chunks());
            }
        } catch (RuntimeException exception) {
            DocumentIngestion failed = failedIngestion(
                    ingestion,
                    ingestion.currentStage(),
                    exception.getMessage(),
                    ingestion.chunkCount(),
                    ingestion.embeddedChunkCount()
            );
            return new DocumentIngestionResult(failed, null, List.of());
        }
    }

    public DocumentIngestionResult reuploadAndIngest(
            UUID knowledgeBaseId,
            UUID documentId,
            String tenantId,
            MultipartFile file,
            int chunkSize,
            int overlap,
            String chunkingStrategy,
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
            ingestion = newIngestion(
                ingestion.id(), tenantId, knowledgeBaseId, documentId,
                storedFile.originalFileName(), storedFile.contentType(),
                storedFile.fileSize(), storedFile.sha256(),
                storedFile.path().toString(),
                sourceTypeFromName(storedFile.originalFileName()),
                DocumentIngestionStatus.UPLOADED, DocumentIngestionStage.UPLOAD,
                null, null, 0, 0,
                ingestion.metadata(), ingestion.createdAt(), Instant.now(), null
            );
            ingestionStore.save(ingestion);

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

            // Delete old chunks before inserting new ones (avoids (document_id, chunk_index) unique constraint violation)
            knowledgeBaseService.deleteChunksByIds(oldChunkIds);
            deleteOldFile(oldStoragePath);

            // Save new chunks
            ingestion = updateState(ingestion, DocumentIngestionStatus.CHUNKING, DocumentIngestionStage.CHUNK, null, null);
            Map<String, Object> effectiveMetadata = (metadata != null && !metadata.isEmpty())
                    ? metadata
                    : existingDocument.metadata();
            Map<String, Object> chunkMetadata = documentMetadata(effectiveMetadata, ingestion.id(), storedFile, content);
            DocumentImportResult imported = knowledgeBaseService.replaceDocumentChunks(
                    knowledgeBaseId, documentId, tenantId,
                    extracted.sourceType(), storedFile.storageUri(),
                    content, chunkSize, overlap, chunkMetadata,
                    chunkingStrategy
            );

            ingestion = newIngestion(
                ingestion.id(), ingestion.tenantId(), ingestion.knowledgeBaseId(),
                imported.document().id(),
                ingestion.originalFileName(), ingestion.contentType(),
                ingestion.fileSize(), ingestion.sha256(),
                ingestion.storagePath(),
                extracted.sourceType(),
                DocumentIngestionStatus.CHUNKING, DocumentIngestionStage.CHUNK,
                null, null,
                imported.chunks().size(), 0,
                ingestion.metadata(),
                ingestion.createdAt(), Instant.now(), null
            );
            ingestionStore.save(ingestion);

            if (!autoEmbed) {
                DocumentIngestion ready = readyIngestion(ingestion, imported.chunks().size(), 0);
                return new DocumentIngestionResult(ready, imported.document(), imported.chunks());
            }

            // Auto-embed
            ingestion = updateState(ingestion, DocumentIngestionStatus.EMBEDDING, DocumentIngestionStage.EMBED, null, null);
            EmbeddingJobResult embedding = knowledgeBaseService.embedDocumentChunks(documentId);

            KnowledgeDocument refreshed = knowledgeBaseService.listDocuments(knowledgeBaseId).stream()
                .filter(doc -> doc.id().equals(documentId))
                .findFirst()
                .orElse(imported.document());
            DocumentIngestion ready = readyIngestion(ingestion, imported.chunks().size(), embedding.embeddedChunks());
            return new DocumentIngestionResult(ready, refreshed, imported.chunks());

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

    public List<DocumentIngestion> listIngestions(UUID knowledgeBaseId) {
        return ingestionStore.findByKnowledgeBaseId(knowledgeBaseId);
    }

    public DocumentIngestion getIngestion(UUID ingestionId) {
        return ingestionStore.findById(ingestionId)
                .orElseThrow(() -> new IllegalArgumentException("Document ingestion not found: " + ingestionId));
    }

    public void deleteIngestion(UUID ingestionId) {
        DocumentIngestion ingestion = ingestionStore.findById(ingestionId)
                .orElseThrow(() -> new IllegalArgumentException("Document ingestion not found: " + ingestionId));
        deleteOldFile(ingestion.storagePath());
        ingestionStore.deleteById(ingestionId);
    }

    private DocumentIngestion updateState(
            DocumentIngestion ingestion,
            DocumentIngestionStatus status,
            DocumentIngestionStage stage,
            String errorMessage,
            DocumentIngestionStage errorStage
    ) {
        DocumentIngestion updated = newIngestion(
                ingestion.id(),
                ingestion.tenantId(),
                ingestion.knowledgeBaseId(),
                ingestion.documentId(),
                ingestion.originalFileName(),
                ingestion.contentType(),
                ingestion.fileSize(),
                ingestion.sha256(),
                ingestion.storagePath(),
                ingestion.sourceType(),
                status,
                stage,
                errorMessage,
                errorStage,
                ingestion.chunkCount(),
                ingestion.embeddedChunkCount(),
                ingestion.metadata(),
                ingestion.createdAt(),
                Instant.now(),
                status == DocumentIngestionStatus.READY || status == DocumentIngestionStatus.FAILED ? Instant.now() : null
        );
        return ingestionStore.save(updated);
    }

    private DocumentIngestion readyIngestion(DocumentIngestion ingestion, int chunkCount, int embeddedChunkCount) {
        DocumentIngestion ready = newIngestion(
                ingestion.id(),
                ingestion.tenantId(),
                ingestion.knowledgeBaseId(),
                ingestion.documentId(),
                ingestion.originalFileName(),
                ingestion.contentType(),
                ingestion.fileSize(),
                ingestion.sha256(),
                ingestion.storagePath(),
                ingestion.sourceType(),
                DocumentIngestionStatus.READY,
                DocumentIngestionStage.COMPLETE,
                null,
                null,
                chunkCount,
                embeddedChunkCount,
                ingestion.metadata(),
                ingestion.createdAt(),
                Instant.now(),
                Instant.now()
        );
        return ingestionStore.save(ready);
    }

    private DocumentIngestion failedIngestion(
            DocumentIngestion ingestion,
            DocumentIngestionStage errorStage,
            String errorMessage,
            int chunkCount,
            int embeddedChunkCount
    ) {
        DocumentIngestion failed = newIngestion(
                ingestion.id(),
                ingestion.tenantId(),
                ingestion.knowledgeBaseId(),
                ingestion.documentId(),
                ingestion.originalFileName(),
                ingestion.contentType(),
                ingestion.fileSize(),
                ingestion.sha256(),
                ingestion.storagePath(),
                ingestion.sourceType(),
                DocumentIngestionStatus.FAILED,
                ingestion.currentStage(),
                errorMessage,
                errorStage,
                chunkCount,
                embeddedChunkCount,
                ingestion.metadata(),
                ingestion.createdAt(),
                Instant.now(),
                Instant.now()
        );
        return ingestionStore.save(failed);
    }

    private DocumentIngestion newIngestion(
            UUID id,
            String tenantId,
            UUID knowledgeBaseId,
            UUID documentId,
            String originalFileName,
            String contentType,
            long fileSize,
            String sha256,
            String storagePath,
            DocumentSourceType sourceType,
            DocumentIngestionStatus status,
            DocumentIngestionStage currentStage,
            String errorMessage,
            DocumentIngestionStage errorStage,
            int chunkCount,
            int embeddedChunkCount,
            Map<String, Object> metadata,
            Instant createdAt,
            Instant updatedAt,
            Instant completedAt
    ) {
        return new DocumentIngestion(
                id,
                tenantId,
                knowledgeBaseId,
                documentId,
                originalFileName == null || originalFileName.isBlank() ? "document" : originalFileName,
                contentType,
                fileSize,
                sha256 == null ? "" : sha256,
                storagePath == null ? "" : storagePath,
                sourceType,
                status,
                currentStage,
                errorMessage,
                errorStage,
                chunkCount,
                embeddedChunkCount,
                metadata == null ? Map.of() : Map.copyOf(metadata),
                createdAt,
                updatedAt,
                completedAt
        );
    }

    private Map<String, Object> documentMetadata(
            Map<String, Object> metadata,
            UUID ingestionId,
            StoredDocumentFile file,
            String content
    ) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (metadata != null) {
            merged.putAll(metadata);
        }
        merged.put("ingestionId", ingestionId.toString());
        merged.put("originalFileName", file.originalFileName());
        merged.put("contentType", file.contentType() == null ? "" : file.contentType());
        merged.put("fileSize", file.fileSize());
        merged.put("sha256", file.sha256());
        merged.put("summary", summary(content));
        return Map.copyOf(merged);
    }

    private String summary(String content) {
        String normalized = content.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= 280) {
            return normalized;
        }
        return normalized.substring(0, 277) + "...";
    }

    private DocumentSourceType sourceTypeFromName(String fileName) {
        String lower = fileName == null ? "" : fileName.toLowerCase();
        if (lower.endsWith(".pdf")) {
            return DocumentSourceType.PDF;
        }
        if (lower.endsWith(".docx")) {
            return DocumentSourceType.WORD;
        }
        if (lower.endsWith(".md")) {
            return DocumentSourceType.MARKDOWN;
        }
        return DocumentSourceType.TEXT;
    }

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
}
