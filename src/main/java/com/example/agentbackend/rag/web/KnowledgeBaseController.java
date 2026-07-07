package com.example.agentbackend.rag.web;

import com.example.agentbackend.rag.domain.DocumentChunk;
import com.example.agentbackend.rag.domain.DocumentIngestion;
import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.domain.KnowledgeBase;
import com.example.agentbackend.rag.domain.KnowledgeDocument;
import com.example.agentbackend.rag.eval.RagEvalCase;
import com.example.agentbackend.rag.eval.RagEvalReport;
import com.example.agentbackend.rag.eval.RagEvaluationService;
import com.example.agentbackend.rag.service.DocumentChunker;
import com.example.agentbackend.rag.service.DocumentIngestionResult;
import com.example.agentbackend.rag.service.DocumentIngestionService;
import com.example.agentbackend.rag.service.DocumentImportResult;
import com.example.agentbackend.rag.service.EmbeddingJobResult;
import com.example.agentbackend.rag.service.KnowledgeBaseNotFoundException;
import com.example.agentbackend.rag.service.KnowledgeBaseService;
import com.example.agentbackend.rag.service.KnowledgeSearchResponse;
import com.example.agentbackend.rag.service.KnowledgeSearchResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/knowledge-bases")
public class KnowledgeBaseController {

    private final KnowledgeBaseService knowledgeBaseService;
    private final RagEvaluationService ragEvaluationService;
    private final DocumentIngestionService documentIngestionService;
    private final ObjectMapper objectMapper;
    private final Environment environment;

    public KnowledgeBaseController(
            KnowledgeBaseService knowledgeBaseService,
            RagEvaluationService ragEvaluationService,
            DocumentIngestionService documentIngestionService,
            ObjectMapper objectMapper,
            Environment environment
    ) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.ragEvaluationService = ragEvaluationService;
        this.documentIngestionService = documentIngestionService;
        this.objectMapper = objectMapper;
        this.environment = environment;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeBase createKnowledgeBase(@Valid @RequestBody CreateKnowledgeBaseRequest request) {
        return knowledgeBaseService.createKnowledgeBase(
                request.tenantId(),
                request.name(),
                request.description(),
                request.metadata()
        );
    }

    @GetMapping
    public List<KnowledgeBase> listKnowledgeBases(@RequestParam String tenantId) {
        return knowledgeBaseService.listKnowledgeBases(tenantId);
    }

    @PostMapping("/{knowledgeBaseId}/documents")
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeDocument registerDocument(
            @PathVariable UUID knowledgeBaseId,
            @Valid @RequestBody RegisterDocumentRequest request
    ) {
        return knowledgeBaseService.registerDocument(
                knowledgeBaseId,
                request.tenantId(),
                request.title(),
                request.sourceType(),
                request.sourceUri(),
                request.metadata()
        );
    }

    @PostMapping("/{knowledgeBaseId}/documents/import")
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentImportResult importDocument(
            @PathVariable UUID knowledgeBaseId,
            @Valid @RequestBody ImportDocumentRequest request
    ) {
        String chunkingStrategy = request.chunkingStrategy() != null
                ? request.chunkingStrategy()
                : environment.getProperty("agent.rag.chunking.strategy", "fixed");
        return knowledgeBaseService.importDocument(
                knowledgeBaseId,
                request.tenantId(),
                request.title(),
                request.sourceType(),
                request.sourceUri(),
                request.content(),
                request.chunkSize(),
                request.overlap(),
                request.metadata(),
                chunkingStrategy
        );
    }

    @PostMapping(value = "/{knowledgeBaseId}/documents/uploads", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentIngestionResult uploadDocument(
            @PathVariable UUID knowledgeBaseId,
            @RequestParam String tenantId,
            @RequestParam String title,
            @RequestParam MultipartFile file,
            @RequestParam(required = false) Integer chunkSize,
            @RequestParam(required = false) Integer overlap,
            @RequestParam(required = false) String chunkingStrategy,
            @RequestParam(required = false) String metadataJson,
            @RequestParam(defaultValue = "true") boolean autoEmbed
    ) {
        if (chunkingStrategy == null) {
            chunkingStrategy = environment.getProperty("agent.rag.chunking.strategy", "fixed");
        }
        return documentIngestionService.uploadAndIngest(
                knowledgeBaseId,
                tenantId,
                title,
                file,
                chunkSize == null ? DocumentChunker.DEFAULT_CHUNK_SIZE : chunkSize,
                overlap == null ? DocumentChunker.DEFAULT_OVERLAP : overlap,
                chunkingStrategy,
                autoEmbed,
                parseMetadata(metadataJson)
        );
    }

    @PostMapping(value = "/{knowledgeBaseId}/documents/{documentId}/reupload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DocumentIngestionResult reuploadDocument(
            @PathVariable UUID knowledgeBaseId,
            @PathVariable UUID documentId,
            @RequestParam String tenantId,
            @RequestParam MultipartFile file,
            @RequestParam(required = false) Integer chunkSize,
            @RequestParam(required = false) Integer overlap,
            @RequestParam(required = false) String chunkingStrategy,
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
                chunkingStrategy,
                autoEmbed,
                parseMetadata(metadataJson)
        );
    }

    @GetMapping("/{knowledgeBaseId}/documents")
    public List<KnowledgeDocument> listDocuments(@PathVariable UUID knowledgeBaseId) {
        return knowledgeBaseService.listDocuments(knowledgeBaseId);
    }

    @GetMapping("/{knowledgeBaseId}/ingestions")
    public List<DocumentIngestion> listIngestions(@PathVariable UUID knowledgeBaseId) {
        return documentIngestionService.listIngestions(knowledgeBaseId);
    }

    @GetMapping("/ingestions/{ingestionId}")
    public DocumentIngestion getIngestion(@PathVariable UUID ingestionId) {
        return documentIngestionService.getIngestion(ingestionId);
    }

    @GetMapping("/documents/{documentId}/chunks")
    public List<DocumentChunk> listChunks(@PathVariable UUID documentId) {
        return knowledgeBaseService.listChunks(documentId);
    }

    @PostMapping("/documents/{documentId}/embeddings")
    public EmbeddingJobResult embedDocument(@PathVariable UUID documentId) {
        return knowledgeBaseService.embedDocumentChunks(documentId);
    }

    @DeleteMapping("/{knowledgeBaseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteKnowledgeBase(@PathVariable UUID knowledgeBaseId) {
        knowledgeBaseService.deleteKnowledgeBase(knowledgeBaseId);
    }

    @DeleteMapping("/{knowledgeBaseId}/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(
            @PathVariable UUID knowledgeBaseId,
            @PathVariable UUID documentId
    ) {
        knowledgeBaseService.deleteDocument(knowledgeBaseId, documentId);
    }

    @DeleteMapping("/ingestions/{ingestionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteIngestion(@PathVariable UUID ingestionId) {
        documentIngestionService.deleteIngestion(ingestionId);
    }

    @GetMapping("/chunks/{chunkId}")
    public DocumentChunk getChunk(@PathVariable UUID chunkId) {
        return knowledgeBaseService.getChunk(chunkId);
    }

    @DeleteMapping("/chunks/{chunkId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteChunk(@PathVariable UUID chunkId) {
        knowledgeBaseService.deleteChunk(chunkId);
    }

    @GetMapping("/{knowledgeBaseId}/search")
    public List<KnowledgeSearchResult> search(
            @PathVariable UUID knowledgeBaseId,
            @RequestParam String tenantId,
            @RequestParam String query,
            @RequestParam(defaultValue = "5") int topK
    ) {
        return knowledgeBaseService.search(knowledgeBaseId, tenantId, query, topK);
    }

    @GetMapping("/{knowledgeBaseId}/search-with-trace")
    public KnowledgeSearchResponse searchWithTrace(
            @PathVariable UUID knowledgeBaseId,
            @RequestParam String tenantId,
            @RequestParam String query,
            @RequestParam(defaultValue = "5") int topK
    ) {
        return knowledgeBaseService.searchWithTrace(knowledgeBaseId, tenantId, query, topK);
    }

    @PostMapping("/{knowledgeBaseId}/eval")
    public RagEvalReport evaluate(
            @PathVariable UUID knowledgeBaseId,
            @Valid @RequestBody RagEvalRequest request
    ) {
        return ragEvaluationService.evaluate(
                knowledgeBaseId,
                request.tenantId(),
                request.topK(),
                request.cases()
        );
    }

    @ExceptionHandler(KnowledgeBaseNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse handleNotFound(KnowledgeBaseNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleBadRequest(IllegalArgumentException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    public record CreateKnowledgeBaseRequest(
            @NotBlank String tenantId,
            @NotBlank String name,
            String description,
            Map<String, Object> metadata
    ) {
    }

    public record RegisterDocumentRequest(
            @NotBlank String tenantId,
            @NotBlank String title,
            @NotNull DocumentSourceType sourceType,
            String sourceUri,
            Map<String, Object> metadata
    ) {
    }

    public record ImportDocumentRequest(
            @NotBlank String tenantId,
            @NotBlank String title,
            @NotNull DocumentSourceType sourceType,
            String sourceUri,
            @NotBlank String content,
            Integer chunkSize,
            Integer overlap,
            String chunkingStrategy,
            Map<String, Object> metadata
    ) {
        public ImportDocumentRequest {
            chunkSize = chunkSize == null ? DocumentChunker.DEFAULT_CHUNK_SIZE : chunkSize;
            overlap = overlap == null ? DocumentChunker.DEFAULT_OVERLAP : overlap;
        }
    }

    public record RagEvalRequest(
            @NotBlank String tenantId,
            Integer topK,
            @NotNull List<RagEvalCase> cases
    ) {
        public RagEvalRequest {
            topK = topK == null ? 3 : topK;
        }
    }

    public record ErrorResponse(String message) {
    }

    private Map<String, Object> parseMetadata(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(metadataJson, new TypeReference<Map<String, Object>>() {
            });
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new IllegalArgumentException("metadataJson must be a valid JSON object");
        }
    }
}
