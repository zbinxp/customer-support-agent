package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentIngestion;
import com.example.agentbackend.rag.domain.DocumentIngestionStage;
import com.example.agentbackend.rag.domain.DocumentIngestionStatus;
import com.example.agentbackend.rag.domain.DocumentChunk;
import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.domain.KnowledgeDocument;
import com.example.agentbackend.rag.store.DocumentIngestionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);

    private final DocumentFileStorage fileStorage;
    private final DocumentTextExtractionService textExtractionService;
    private final KnowledgeBaseService knowledgeBaseService;
    private final DocumentIngestionStore ingestionStore;
    private final ThreadPoolTaskExecutor ingestionExecutor;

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
        this.ingestionExecutor = new ThreadPoolTaskExecutor();
        this.ingestionExecutor.setCorePoolSize(2);
        this.ingestionExecutor.setMaxPoolSize(4);
        this.ingestionExecutor.setThreadNamePrefix("ingestion-");
        this.ingestionExecutor.initialize();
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

        log.info("File uploaded, starting async ingestion for ingestionId={} fileName={}", ingestionId, storedFile.originalFileName());
        // Must submit to executor explicitly — @Async doesn't work for self-invocation
        var kbid = knowledgeBaseId;
        var tid = tenantId;
        var ttl = title;
        var sf = storedFile;
        var cs = chunkSize;
        var ol = overlap;
        var cstrat = chunkingStrategy;
        var autoEmb = autoEmbed;
        var meta = metadata;
        var ing = ingestion;
        var n = now;
        ingestionExecutor.submit(() -> processIngestionAsync(
                kbid, tid, ttl, sf,
                cs, ol, cstrat, autoEmb,
                meta, ing, n
        ));

        // Return immediately with UPLOADED status — frontend polls for progress
        return new DocumentIngestionResult(ingestion, null, List.of());
    }

    private void processIngestionAsync(
            UUID knowledgeBaseId,
            String tenantId,
            String title,
            StoredDocumentFile storedFile,
            int chunkSize,
            int overlap,
            String chunkingStrategy,
            boolean autoEmbed,
            Map<String, Object> metadata,
            DocumentIngestion ingestion,
            Instant now
    ) {
        try {
            if (!textExtractionService.supports(storedFile)) {
                failedIngestion(ingestion, DocumentIngestionStage.UPLOAD,
                        "Unsupported file type. Supported: pdf, docx, md, txt.", 0, 0);
                return;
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
                    knowledgeBaseId, tenantId, title,
                    extracted.sourceType(), storedFile.storageUri(),
                    content, chunkSize, overlap, documentMetadata, chunkingStrategy
            );
            ingestion = newIngestion(
                    ingestion.id(), ingestion.tenantId(), ingestion.knowledgeBaseId(),
                    imported.document().id(),
                    ingestion.originalFileName(), ingestion.contentType(),
                    ingestion.fileSize(), ingestion.sha256(), ingestion.storagePath(),
                    extracted.sourceType(),
                    DocumentIngestionStatus.CHUNKING, DocumentIngestionStage.CHUNK,
                    null, null,
                    imported.chunks().size(), 0,
                    ingestion.metadata(), ingestion.createdAt(), Instant.now(), null
            );
            ingestionStore.save(ingestion);

            if (autoEmbed) {
                ingestion = updateState(ingestion, DocumentIngestionStatus.EMBEDDING, DocumentIngestionStage.EMBED, null, null);
                var embedding = knowledgeBaseService.embedDocumentChunks(imported.document().id());
                readyIngestion(ingestion, imported.chunks().size(), embedding.embeddedChunks());
            } else {
                readyIngestion(ingestion, imported.chunks().size(), 0);
            }

            log.info("Async ingestion complete for ingestionId={}", ingestion.id());

        } catch (RuntimeException exception) {
            log.error("Async ingestion failed for ingestionId={}: {}", ingestion.id(), exception.getMessage());
            failedIngestion(ingestion, ingestion.currentStage(), exception.getMessage(),
                    ingestion.chunkCount(), ingestion.embeddedChunkCount());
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
        // Validate document exists and capture old data
        KnowledgeDocument existingDocument = knowledgeBaseService.listDocuments(knowledgeBaseId).stream()
                .filter(doc -> doc.id().equals(documentId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));

        // Capture old chunk IDs and storage path before anything changes
        List<UUID> oldChunkIds = knowledgeBaseService.listChunks(documentId).stream()
                .map(DocumentChunk::id)
                .toList();
        List<DocumentIngestion> oldIngestions = ingestionStore.findReadyByDocumentId(documentId);
        String oldStoragePath = oldIngestions.stream()
                .filter(ingestion -> !ingestion.storagePath().isBlank())
                .findFirst()
                .map(DocumentIngestion::storagePath)
                .orElse("");

        // Store file
        UUID ingestionId = UUID.randomUUID();
        Instant now = Instant.now();
        StoredDocumentFile storedFile;
        try {
            storedFile = fileStorage.store(tenantId, knowledgeBaseId, ingestionId, file);
        } catch (RuntimeException exception) {
            DocumentIngestion failed = newIngestion(
                    ingestionId, tenantId, knowledgeBaseId, documentId,
                    file == null ? "document" : file.getOriginalFilename(),
                    file == null ? null : file.getContentType(),
                    file == null ? 0 : file.getSize(), "", "",
                    DocumentSourceType.TEXT,
                    DocumentIngestionStatus.FAILED, DocumentIngestionStage.UPLOAD,
                    exception.getMessage(), DocumentIngestionStage.UPLOAD,
                    0, 0,
                    metadata == null ? Map.of() : Map.copyOf(metadata),
                    now, Instant.now(), Instant.now()
            );
            ingestionStore.save(failed);
            return new DocumentIngestionResult(failed, null, List.of());
        }

        DocumentIngestion ingestion = newIngestion(
                ingestionId, tenantId, knowledgeBaseId, documentId,
                storedFile.originalFileName(), storedFile.contentType(),
                storedFile.fileSize(), storedFile.sha256(),
                storedFile.path().toString(),
                sourceTypeFromName(storedFile.originalFileName()),
                DocumentIngestionStatus.UPLOADED, DocumentIngestionStage.UPLOAD,
                null, null, 0, 0,
                metadata == null ? Map.of() : Map.copyOf(metadata),
                now, now, null
        );
        ingestionStore.save(ingestion);

        log.info("File stored for reupload, starting async processing for ingestionId={}", ingestionId);
        var kbid = knowledgeBaseId;
        var docid = documentId;
        var tid = tenantId;
        var sf = storedFile;
        var ocids = oldChunkIds;
        var osp = oldStoragePath;
        var cs = chunkSize;
        var ol = overlap;
        var cstrat = chunkingStrategy;
        var autoEmb = autoEmbed;
        var meta = metadata;
        var exdoc = existingDocument;
        var ing = ingestion;
        var n = now;
        ingestionExecutor.submit(() -> processReuploadAsync(
                kbid, docid, tid, sf,
                ocids, osp,
                cs, ol, cstrat, autoEmb,
                meta, exdoc, ing, n
        ));

        return new DocumentIngestionResult(ingestion, null, List.of());
    }

    private void processReuploadAsync(
            UUID knowledgeBaseId, UUID documentId, String tenantId,
            StoredDocumentFile storedFile,
            List<UUID> oldChunkIds, String oldStoragePath,
            int chunkSize, int overlap, String chunkingStrategy, boolean autoEmbed,
            Map<String, Object> metadata, KnowledgeDocument existingDocument,
            DocumentIngestion ingestion, Instant now
    ) {
        try {
            if (!textExtractionService.supports(storedFile)) {
                throw new IllegalArgumentException("Unsupported file type. Supported: pdf, docx, md, txt.");
            }

            ingestion = updateState(ingestion, DocumentIngestionStatus.PARSING, DocumentIngestionStage.PARSE, null, null);
            ExtractedDocumentText extracted = textExtractionService.extract(storedFile);
            String content = extracted.text() == null ? "" : extracted.text().trim();
            if (content.isBlank()) {
                throw new IllegalArgumentException("No extractable text found in uploaded document");
            }

            // Delete old chunks and file
            knowledgeBaseService.deleteChunksByIds(oldChunkIds);
            deleteOldFile(oldStoragePath);

            // Chunk new content
            ingestion = updateState(ingestion, DocumentIngestionStatus.CHUNKING, DocumentIngestionStage.CHUNK, null, null);
            Map<String, Object> effectiveMetadata = (metadata != null && !metadata.isEmpty())
                    ? metadata
                    : existingDocument.metadata();
            Map<String, Object> chunkMetadata = documentMetadata(effectiveMetadata, ingestion.id(), storedFile, content);
            DocumentImportResult imported = knowledgeBaseService.replaceDocumentChunks(
                    knowledgeBaseId, documentId, tenantId,
                    extracted.sourceType(), storedFile.storageUri(),
                    content, chunkSize, overlap, chunkMetadata, chunkingStrategy
            );

            ingestion = newIngestion(
                    ingestion.id(), tenantId, knowledgeBaseId, imported.document().id(),
                    ingestion.originalFileName(), ingestion.contentType(),
                    ingestion.fileSize(), ingestion.sha256(), ingestion.storagePath(),
                    extracted.sourceType(),
                    DocumentIngestionStatus.CHUNKING, DocumentIngestionStage.CHUNK,
                    null, null, imported.chunks().size(), 0,
                    ingestion.metadata(), ingestion.createdAt(), Instant.now(), null
            );
            ingestionStore.save(ingestion);

            if (autoEmbed) {
                ingestion = updateState(ingestion, DocumentIngestionStatus.EMBEDDING, DocumentIngestionStage.EMBED, null, null);
                knowledgeBaseService.embedDocumentChunks(documentId);
                readyIngestion(ingestion, imported.chunks().size(), imported.chunks().size());
            } else {
                readyIngestion(ingestion, imported.chunks().size(), 0);
            }

            log.info("Async reupload complete for ingestionId={}", ingestion.id());

        } catch (RuntimeException exception) {
            log.error("Async reupload failed for ingestionId={}: {}", ingestion.id(), exception.getMessage());
            failedIngestion(ingestion, ingestion.currentStage(), exception.getMessage(),
                    ingestion.chunkCount(), ingestion.embeddedChunkCount());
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
