package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.ChunkEmbeddingStatus;
import com.example.agentbackend.rag.domain.DocumentChunk;
import com.example.agentbackend.rag.domain.DocumentStatus;
import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.domain.DocumentIngestion;
import com.example.agentbackend.rag.domain.KnowledgeBase;
import com.example.agentbackend.rag.domain.KnowledgeDocument;
import com.example.agentbackend.rag.model.EmbeddingRequest;
import com.example.agentbackend.rag.model.EmbeddingResponse;
import com.example.agentbackend.rag.model.EmbeddingModelClient;
import com.example.agentbackend.rag.rerank.RerankCandidate;
import com.example.agentbackend.model.ModelProviderService;
import com.example.agentbackend.rag.model.EmbeddingClientFactory;
import com.example.agentbackend.rag.rerank.RerankClientFactory;
import com.example.agentbackend.rag.rerank.RerankModelClient;
import com.example.agentbackend.rag.rerank.RerankRequest;
import com.example.agentbackend.rag.rerank.RerankResult;
import com.example.agentbackend.rag.rewrite.QueryRewriteRequest;
import com.example.agentbackend.rag.rewrite.QueryRewriteResult;
import com.example.agentbackend.rag.store.DocumentChunkStore;
import com.example.agentbackend.rag.store.DocumentIngestionStore;
import com.example.agentbackend.rag.store.KnowledgeBaseStore;
import com.example.agentbackend.rag.store.KnowledgeDocumentStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class KnowledgeBaseService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseService.class);

    private final KnowledgeBaseStore knowledgeBaseStore;
    private final KnowledgeDocumentStore documentStore;
    private final DocumentChunkStore chunkStore;
    private final DocumentIngestionStore ingestionStore;
    private final DocumentChunker documentChunker;
    private final EmbeddingModelClient embeddingModelClient;
    private final EmbeddingClientFactory embeddingClientFactory;
    private final RerankClientFactory rerankClientFactory;
    private final ModelProviderService modelProviderService;
    private final QueryRewriteService queryRewriteService;
    private final RerankModelClient rerankModelClient;

    public KnowledgeBaseService(
            KnowledgeBaseStore knowledgeBaseStore,
            KnowledgeDocumentStore documentStore,
            DocumentChunkStore chunkStore,
            DocumentIngestionStore ingestionStore,
            DocumentChunker documentChunker,
            EmbeddingModelClient embeddingModelClient,
            EmbeddingClientFactory embeddingClientFactory,
            RerankClientFactory rerankClientFactory,
            ModelProviderService modelProviderService,
            QueryRewriteService queryRewriteService,
            RerankModelClient rerankModelClient
    ) {
        this.knowledgeBaseStore = knowledgeBaseStore;
        this.documentStore = documentStore;
        this.chunkStore = chunkStore;
        this.ingestionStore = ingestionStore;
        this.documentChunker = documentChunker;
        this.embeddingModelClient = embeddingModelClient;
        this.embeddingClientFactory = embeddingClientFactory;
        this.rerankClientFactory = rerankClientFactory;
        this.modelProviderService = modelProviderService;
        this.queryRewriteService = queryRewriteService;
        this.rerankModelClient = rerankModelClient;
    }

    private EmbeddingModelClient resolveEmbeddingClient(String tenantId) {
        var provider = modelProviderService.getDefaultByCapability(tenantId, "embedding");
        return provider.map(p -> embeddingClientFactory.createClient(p)).orElse(embeddingModelClient);
    }

    private RerankModelClient resolveRerankClient(String tenantId) {
        var provider = modelProviderService.getDefaultByCapability(tenantId, "rerank");
        return provider.map(p -> rerankClientFactory.createClient(p)).orElse(rerankModelClient);
    }

    public KnowledgeBase createKnowledgeBase(
            String tenantId,
            String name,
            String description,
            Map<String, Object> metadata
    ) {
        Instant now = Instant.now();
        return knowledgeBaseStore.save(new KnowledgeBase(
                UUID.randomUUID(),
                tenantId,
                name,
                description,
                metadata == null ? Map.of() : Map.copyOf(metadata),
                now,
                now
        ));
    }

    public List<KnowledgeBase> listKnowledgeBases(String tenantId) {
        return knowledgeBaseStore.findByTenantId(tenantId);
    }

    public KnowledgeDocument registerDocument(
            UUID knowledgeBaseId,
            String tenantId,
            String title,
            DocumentSourceType sourceType,
            String sourceUri,
            Map<String, Object> metadata
    ) {
        KnowledgeBase knowledgeBase = knowledgeBaseStore.findById(knowledgeBaseId)
                .orElseThrow(() -> new KnowledgeBaseNotFoundException(knowledgeBaseId));
        if (!knowledgeBase.tenantId().equals(tenantId)) {
            throw new KnowledgeBaseNotFoundException(knowledgeBaseId);
        }

        Instant now = Instant.now();
        return documentStore.save(new KnowledgeDocument(
                UUID.randomUUID(),
                knowledgeBaseId,
                tenantId,
                title,
                sourceType,
                sourceUri,
                DocumentStatus.PENDING_PARSE,
                metadata == null ? Map.of() : Map.copyOf(metadata),
                now,
                now
        ));
    }

    public List<KnowledgeDocument> listDocuments(UUID knowledgeBaseId) {
        return documentStore.findByKnowledgeBaseId(knowledgeBaseId);
    }

    public DocumentImportResult importDocument(
            UUID knowledgeBaseId,
            String tenantId,
            String title,
            DocumentSourceType sourceType,
            String sourceUri,
            String content,
            int chunkSize,
            int overlap,
            Map<String, Object> metadata
    ) {
        KnowledgeDocument registered = registerDocument(
                knowledgeBaseId,
                tenantId,
                title,
                sourceType,
                sourceUri,
                metadata
        );

        List<DocumentChunker.ChunkDraft> drafts = documentChunker.chunk(content, chunkSize, overlap);
        List<DocumentChunk> chunks = new java.util.ArrayList<>();
        Instant now = Instant.now();
        for (int i = 0; i < drafts.size(); i++) {
            DocumentChunker.ChunkDraft draft = drafts.get(i);
            chunks.add(new DocumentChunk(
                    UUID.randomUUID(),
                    knowledgeBaseId,
                    registered.id(),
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
                    "section",
                    null,
                    null,
                    now
            ));
        }
        chunkStore.saveAll(chunks);

        KnowledgeDocument chunkedDocument = new KnowledgeDocument(
                registered.id(),
                registered.knowledgeBaseId(),
                registered.tenantId(),
                registered.title(),
                registered.sourceType(),
                registered.sourceUri(),
                DocumentStatus.CHUNKED,
                registered.metadata(),
                registered.createdAt(),
                Instant.now()
        );
        documentStore.save(chunkedDocument);
        return new DocumentImportResult(chunkedDocument, chunks);
    }

    public List<DocumentChunk> listChunks(UUID documentId) {
        return chunkStore.findByDocumentId(documentId);
    }

    public void deleteChunksByIds(List<UUID> chunkIds) {
        chunkStore.deleteAllById(chunkIds);
    }

    public void deleteKnowledgeBase(UUID knowledgeBaseId) {
        KnowledgeBase knowledgeBase = knowledgeBaseStore.findById(knowledgeBaseId)
                .orElseThrow(() -> new KnowledgeBaseNotFoundException(knowledgeBaseId));

        // Collect and delete files from disk before cascade-deleting the KB
        List<DocumentIngestion> ingestions = ingestionStore.findByKnowledgeBaseId(knowledgeBaseId);
        for (DocumentIngestion ingestion : ingestions) {
            deleteFile(ingestion.storagePath());
        }

        knowledgeBaseStore.deleteById(knowledgeBaseId);
    }

    public void deleteDocument(UUID knowledgeBaseId, UUID documentId) {
        KnowledgeBase knowledgeBase = knowledgeBaseStore.findById(knowledgeBaseId)
                .orElseThrow(() -> new KnowledgeBaseNotFoundException(knowledgeBaseId));

        KnowledgeDocument document = documentStore.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));
        if (!document.knowledgeBaseId().equals(knowledgeBaseId)) {
            throw new IllegalArgumentException("Document does not belong to this knowledge base");
        }

        // Collect and delete files from disk
        List<DocumentIngestion> docIngestions = ingestionStore.findByKnowledgeBaseId(knowledgeBaseId).stream()
                .filter(ingestion -> documentId.equals(ingestion.documentId()))
                .toList();
        for (DocumentIngestion ingestion : docIngestions) {
            deleteFile(ingestion.storagePath());
        }

        // Delete ingestions referencing this document, then the document (cascade deletes chunks)
        docIngestions.forEach(ingestion -> ingestionStore.deleteById(ingestion.id()));
        documentStore.deleteById(documentId);
    }

    public DocumentChunk getChunk(UUID chunkId) {
        return chunkStore.findById(chunkId)
                .orElseThrow(() -> new IllegalArgumentException("Chunk not found: " + chunkId));
    }

    public void deleteChunk(UUID chunkId) {
        chunkStore.findById(chunkId)
                .orElseThrow(() -> new IllegalArgumentException("Chunk not found: " + chunkId));
        chunkStore.deleteById(chunkId);
    }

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
                    "section",
                    null,
                    null,
                    now
            ));
        }
        chunkStore.saveAll(chunks);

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
                documentMetadata,
                existing.createdAt(),
                Instant.now()
        );
        documentStore.save(updated);
        return new DocumentImportResult(updated, chunks);
    }

    public EmbeddingJobResult embedDocumentChunks(UUID documentId) {
        KnowledgeDocument document = documentStore.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));
        List<DocumentChunk> chunks = chunkStore.findByDocumentId(documentId);
        List<DocumentChunk> embeddedChunks = new java.util.ArrayList<>();
        long totalLatencyMs = 0;
        String embeddingModel = null;

        var embClient = resolveEmbeddingClient(document.tenantId());
        for (DocumentChunk chunk : chunks) {
            EmbeddingResponse response = embClient.embed(new EmbeddingRequest(chunk.content()));
            totalLatencyMs += response.latencyMs();
            embeddingModel = response.model();
            embeddedChunks.add(new DocumentChunk(
                    chunk.id(),
                    chunk.knowledgeBaseId(),
                    chunk.documentId(),
                    chunk.tenantId(),
                    chunk.chunkIndex(),
                    chunk.sectionTitle(),
                    chunk.content(),
                    chunk.tokenCount(),
                    response.model(),
                    ChunkEmbeddingStatus.EMBEDDED,
                    response.vector(),
                    response.latencyMs(),
                    chunk.metadata(),
                    chunk.hierarchyLevel(),
                    chunk.parentChunkId(),
                    chunk.sectionContext(),
                    chunk.createdAt()
            ));
        }
        chunkStore.saveAll(embeddedChunks);

        KnowledgeDocument embeddedDocument = new KnowledgeDocument(
                document.id(),
                document.knowledgeBaseId(),
                document.tenantId(),
                document.title(),
                document.sourceType(),
                document.sourceUri(),
                DocumentStatus.EMBEDDED,
                document.metadata(),
                document.createdAt(),
                Instant.now()
        );
        documentStore.save(embeddedDocument);

        return new EmbeddingJobResult(documentId, embeddedChunks.size(), embeddingModel, totalLatencyMs);
    }

    public List<KnowledgeSearchResult> search(UUID knowledgeBaseId, String tenantId, String query, int topK) {
        return searchWithTrace(knowledgeBaseId, tenantId, query, topK).results();
    }

    public KnowledgeSearchResponse searchWithTrace(UUID knowledgeBaseId, String tenantId, String query, int topK) {
        return searchWithTrace(knowledgeBaseId, tenantId, query, topK, null, List.of());
    }

    public KnowledgeSearchResponse searchWithTrace(
            UUID knowledgeBaseId,
            String tenantId,
            String query,
            int topK,
            UUID conversationId,
            List<String> recentMessages
    ) {
        KnowledgeBase knowledgeBase = knowledgeBaseStore.findById(knowledgeBaseId)
                .orElseThrow(() -> new KnowledgeBaseNotFoundException(knowledgeBaseId));
        if (!knowledgeBase.tenantId().equals(tenantId)) {
            throw new KnowledgeBaseNotFoundException(knowledgeBaseId);
        }
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Search query must not be blank");
        }

        int limitedTopK = Math.max(1, Math.min(topK, 20));
        QueryRewriteResult rewrite = queryRewriteService.rewrite(new QueryRewriteRequest(
                conversationId,
                knowledgeBaseId,
                tenantId,
                query,
                recentMessages == null ? List.of() : List.copyOf(recentMessages)
        ));
        List<String> retrievalQueries = rewrite.rewrittenQueries().isEmpty()
                ? List.of(rewrite.rewrittenQuery())
                : rewrite.rewrittenQueries();
        int recallLimit = Math.min(50, Math.max(limitedTopK, limitedTopK * 3));

        Map<UUID, RerankCandidate> mergedCandidates = new LinkedHashMap<>();
        for (String retrievalQuery : retrievalQueries) {
            EmbeddingResponse queryEmbedding = resolveEmbeddingClient(tenantId).embed(new EmbeddingRequest(retrievalQuery));
            chunkStore.findNearestEmbedded(tenantId, knowledgeBaseId, queryEmbedding.vector(), recallLimit).stream()
                    .map(candidate -> new RerankCandidate(candidate.chunk(), candidate.retrievalScore()))
                    .forEach(candidate -> mergedCandidates.merge(
                            candidate.chunk().id(),
                            candidate,
                            (existing, next) -> next.retrievalScore() > existing.retrievalScore() ? next : existing
                    ));
        }

        List<RerankCandidate> recallCandidates = mergedCandidates.values().stream()
                .sorted(java.util.Comparator.comparingDouble(RerankCandidate::retrievalScore).reversed())
                .limit(recallLimit)
                .toList();

        List<KnowledgeSearchTraceItem> recallTrace = recallCandidates.stream()
                .map(candidate -> new KnowledgeSearchTraceItem(
                        candidate.chunk().documentId(),
                        candidate.chunk().chunkIndex(),
                        candidate.retrievalScore(),
                        0,
                        candidate.retrievalScore()
                ))
                .toList();
        List<RerankResult> reranked = resolveRerankClient(tenantId).rerank(new RerankRequest(query, rewrite.rewrittenQuery(), recallCandidates));
        List<KnowledgeSearchResult> results = reranked.stream()
                .limit(limitedTopK)
                .map(result -> new KnowledgeSearchResult(
                        result.chunk(),
                        result.finalScore(),
                        result.retrievalScore(),
                        result.rerankScore()
                ))
                .toList();
        List<KnowledgeSearchTraceItem> rerankTrace = reranked.stream()
                .map(result -> new KnowledgeSearchTraceItem(
                        result.chunk().documentId(),
                        result.chunk().chunkIndex(),
                        result.retrievalScore(),
                        result.vectorScore(),
                        result.keywordOverlap(),
                        result.titleBoost(),
                        result.metadataBoost(),
                        result.rerankScore(),
                        result.finalScore()
                ))
                .toList();

        log.info(
                "rag_search originalQuery=\"{}\" rewrittenQuery=\"{}\" rewrittenQueries={} rewriteStrategy={} rewriteReason=\"{}\" intents={} matchedRules={} expandedTerms={} topK={} rerankScores={}",
                query,
                rewrite.rewrittenQuery(),
                retrievalQueries,
                rewrite.strategy(),
                rewrite.reason(),
                rewrite.intents(),
                rewrite.matchedRules(),
                rewrite.expandedTerms(),
                limitedTopK,
                rerankTrace.stream()
                        .map(item -> item.documentId() + "#chunk-" + item.chunkIndex()
                                + ":retrieval=" + round(item.retrievalScore())
                                + ",vector=" + round(item.vectorScore())
                                + ",keyword=" + round(item.keywordOverlap())
                                + ",title=" + round(item.titleBoost())
                                + ",metadata=" + round(item.metadataBoost())
                                + ",rerank=" + round(item.rerankScore())
                                + ",final=" + round(item.finalScore()))
                        .toList()
        );

        return new KnowledgeSearchResponse(
                results,
                new KnowledgeSearchTrace(
                        query,
                        rewrite.rewrittenQuery(),
                        retrievalQueries,
                        rewrite.strategy(),
                        rewrite.reason(),
                        rewrite.expandedTerms(),
                        rewrite.intents(),
                        rewrite.matchedRules(),
                        rewrite.modelAttempted(),
                        recallTrace,
                        rerankTrace
                )
        );
    }

    private double round(double value) {
        return Math.round(value * 10_000.0) / 10_000.0;
    }

    private void deleteFile(String storagePath) {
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
