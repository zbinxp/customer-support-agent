package com.example.agentbackend.rag.service;

import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.MessageRole;
import com.example.agentbackend.model.ChatModelRequest;
import com.example.agentbackend.model.ModelClient;
import com.example.agentbackend.rag.domain.*;
import com.example.agentbackend.rag.service.EvalMetricsCalculator.EvalMetrics;
import com.example.agentbackend.rag.service.EvalMetricsCalculator.RetrievedChunk;
import com.example.agentbackend.rag.store.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Service
public class EvalRunService {

    private static final Logger log = LoggerFactory.getLogger(EvalRunService.class);

    private final EvalRunStore runStore;
    private final EvalCaseStore caseStore;
    private final EvalCaseResultStore resultStore;
    private final KnowledgeBaseService kbService;
    private final EvalMetricsCalculator metricsCalculator;
    private final EvalJudgeService judgeService;
    private final ModelClient modelClient;
    private final ObjectMapper objectMapper;

    public EvalRunService(
            EvalRunStore runStore,
            EvalCaseStore caseStore,
            EvalCaseResultStore resultStore,
            KnowledgeBaseService kbService,
            EvalMetricsCalculator metricsCalculator,
            EvalJudgeService judgeService,
            ModelClient modelClient,
            ObjectMapper objectMapper
    ) {
        this.runStore = runStore;
        this.caseStore = caseStore;
        this.resultStore = resultStore;
        this.kbService = kbService;
        this.metricsCalculator = metricsCalculator;
        this.judgeService = judgeService;
        this.modelClient = modelClient;
        this.objectMapper = objectMapper;
    }

    public EvalRun startRun(UUID datasetId, String tenantId, String name,
                             List<UUID> kbIds, int topK, EvalMode mode) {
        // Reject if a run is already in progress for this dataset
        if (runStore.findRunningByDatasetId(datasetId).isPresent()) {
            throw new IllegalArgumentException("A run is already in progress for this dataset. Wait for it to complete or cancel it first.");
        }

        // Validate mode vs KBs
        if ((mode == EvalMode.RETRIEVAL_ONLY || mode == EvalMode.RETRIEVAL_PLUS_GENERATION)
                && (kbIds == null || kbIds.isEmpty())) {
            throw new IllegalArgumentException("Knowledge bases are required for retrieval mode");
        }

        Instant now = Instant.now();
        Map<String, Object> config = Map.of(
                "topK", topK,
                "evalMode", mode.name()
        );

        EvalRun run = new EvalRun(
                UUID.randomUUID(), datasetId, tenantId,
                name != null ? name : "Run " + now.toString(),
                kbIds == null ? List.of() : List.copyOf(kbIds),
                EvalRunStatus.RUNNING, config, Map.of(),
                0, 0, 0, 0, now, null
        );
        EvalRun saved = runStore.save(run);
        executeRunAsync(run.id());
        return saved;
    }

    public void executeRunAsync(UUID runId) {
        CompletableFuture.runAsync(() -> {
            try {
                executeRun(runId);
            } catch (Exception e) {
                log.error("Run {} failed: {}", runId, e.getMessage());
            }
        });
    }

    public EvalRun executeRun(UUID runId) {
        EvalRun run = runStore.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));

        List<EvalCase> cases = caseStore.findByDatasetId(run.datasetId());
        List<EvalCaseResult> results = new ArrayList<>();
        Instant startedAt = Instant.now();

        int topK = run.config().get("topK") instanceof Number n ? n.intValue() : 5;
        Object modeObj = run.config().get("evalMode");
        EvalMode mode = modeObj instanceof EvalMode em ? em : EvalMode.valueOf(String.valueOf(modeObj));
        boolean needsGeneration = mode == EvalMode.RETRIEVAL_PLUS_GENERATION || mode == EvalMode.GENERATION_ONLY;

        int processed = 0, passed = 0, failed = 0;

        for (EvalCase evalCase : cases) {
            // Check cancellation
            EvalRun current = runStore.findById(runId).orElse(null);
            if (current == null || current.status() == EvalRunStatus.CANCELLED) {
                break;
            }

            Instant caseStart = Instant.now();
            EvalMetrics metrics = new EvalMetrics(false, false, 0, 0, 0);
            List<Map<String, Object>> retrievedChunks = List.of();
            String generatedAnswer = null;
            Double faithfulness = null;
            Double relevance = null;
            String judgeReasoning = null;
            String errorMsg = null;

            try {
                if (mode != EvalMode.GENERATION_ONLY && !run.knowledgeBaseIds().isEmpty()) {
                    // Run retrieval for each KB and merge
                    for (UUID kbId : run.knowledgeBaseIds()) {
                        var searchResponse = kbService.searchWithTrace(
                                kbId, run.tenantId(), evalCase.question(), topK
                        );
                        for (var result : searchResponse.results()) {
                            retrievedChunks = mergeRetrieved(retrievedChunks, result);
                        }
                    }

                    List<RetrievedChunk> chunks = retrievedChunks.stream()
                            .map(m -> new RetrievedChunk(
                                    UUID.fromString((String) m.get("chunkId")),
                                    (int) m.get("chunkIndex"),
                                    UUID.fromString((String) m.get("documentId")),
                                    ((Number) m.getOrDefault("score", 0)).doubleValue(),
                                    ((Number) m.getOrDefault("retrievalScore", 0)).doubleValue(),
                                    ((Number) m.getOrDefault("rerankScore", 0)).doubleValue()
                            ))
                            .toList();

                    metrics = metricsCalculator.compute(
                            chunks, evalCase.expectedDocumentId(), evalCase.expectedChunkIndex()
                    );
                }

                if (needsGeneration) {
                    // Generate answer using LLM
                    String retrievedText = retrievedChunks.isEmpty()
                            ? "No retrieved context."
                            : retrievedChunks.stream()
                            .map(m -> String.valueOf(m.getOrDefault("content", "")))
                            .collect(Collectors.joining("\n---\n"));

                    try {
                        String answerPrompt;
                        if (mode == EvalMode.GENERATION_ONLY) {
                            answerPrompt = "Answer the following question concisely:\n\n" + evalCase.question();
                        } else {
                            answerPrompt = "Answer the following question based on the provided context.\n\n"
                                    + "Context:\n" + retrievedText + "\n\nQuestion:\n" + evalCase.question();
                        }
                        var answerResponse = modelClient.chat(new ChatModelRequest(
                                null,
                                List.of(new Message(null, null, MessageRole.USER, answerPrompt, Map.of(), null))
                        ));
                        generatedAnswer = answerResponse.content();

                        // LLM Judge
                        if (mode != EvalMode.GENERATION_ONLY) {
                            try {
                                var faithResult = judgeService.evaluateFaithfulness(
                                        evalCase.question(), retrievedText, generatedAnswer);
                                faithfulness = faithResult.score();
                                judgeReasoning = faithResult.reasoning();
                            } catch (Exception e) {
                                log.warn("Faithfulness judge failed for case {}: {}", evalCase.id(), e.getMessage());
                            }
                        }

                        try {
                            var relevResult = judgeService.evaluateRelevance(
                                    evalCase.question(), generatedAnswer);
                            relevance = relevResult.score();
                        } catch (Exception e) {
                            log.warn("Relevance judge failed for case {}: {}", evalCase.id(), e.getMessage());
                        }
                    } catch (Exception e) {
                        log.warn("Answer generation failed for case {}: {}", evalCase.id(), e.getMessage());
                        errorMsg = "Answer generation failed: " + e.getMessage();
                    }
                }
            } catch (Exception e) {
                log.warn("Case {} failed: {}", evalCase.id(), e.getMessage());
                errorMsg = e.getMessage();
            }

            long caseLatency = Duration.between(caseStart, Instant.now()).toMillis();
            results.add(new EvalCaseResult(
                    UUID.randomUUID(), runId, evalCase.id(),
                    evalCase.question(), evalCase.goldenAnswer(),
                    retrievedChunks, metrics.top1Hit(), metrics.topKHit(),
                    metrics.mrr(), metrics.ndcg(), metrics.recallAtK(),
                    generatedAnswer, faithfulness, relevance,
                    judgeReasoning, errorMsg, caseLatency, Instant.now()
            ));

            // Update progress after each case
            processed++;
            if (metrics.top1Hit() || metrics.topKHit()) {
                passed++;
            } else if (errorMsg != null) {
                failed++;
            }
            Instant progressNow = Instant.now();
            long elapsed = Duration.between(startedAt, progressNow).toMillis();
            runStore.save(new EvalRun(
                    run.id(), run.datasetId(), run.tenantId(), run.name(),
                    run.knowledgeBaseIds(), EvalRunStatus.RUNNING, run.config(), Map.of(),
                    processed, passed, failed, elapsed,
                    run.createdAt(), null
            ));
        }

        // Save all results
        results.forEach(resultStore::save);

        // Compute aggregated metrics
        Instant completedAt = Instant.now();
        long durationMs = Duration.between(startedAt, completedAt).toMillis();
        int totalCases = cases.size();
        int validCases = totalCases - failed;

        Map<String, Object> aggMetrics = new LinkedHashMap<>();
        aggMetrics.put("top1HitRate", validCases > 0
                ? results.stream().filter(EvalCaseResult::top1Hit).count() / (double) validCases : 0);
        aggMetrics.put("topKHitRate", validCases > 0
                ? results.stream().filter(EvalCaseResult::topKHit).count() / (double) validCases : 0);
        aggMetrics.put("mrr", validCases > 0
                ? results.stream().mapToDouble(EvalCaseResult::mrr).average().orElse(0) : 0);
        aggMetrics.put("ndcg", validCases > 0
                ? results.stream().mapToDouble(EvalCaseResult::ndcg).average().orElse(0) : 0);
        aggMetrics.put("avgFaithfulness", validCases > 0
                ? results.stream().filter(r -> r.faithfulnessScore() != null)
                .mapToDouble(EvalCaseResult::faithfulnessScore).average().orElse(0) : 0);
        aggMetrics.put("avgRelevance", validCases > 0
                ? results.stream().filter(r -> r.answerRelevanceScore() != null)
                .mapToDouble(EvalCaseResult::answerRelevanceScore).average().orElse(0) : 0);

        EvalRun completed = new EvalRun(
                run.id(), run.datasetId(), run.tenantId(), run.name(),
                run.knowledgeBaseIds(),
                totalCases == failed ? EvalRunStatus.FAILED : EvalRunStatus.COMPLETED,
                run.config(), aggMetrics,
                totalCases, passed, failed, durationMs,
                run.createdAt(), completedAt
        );
        return runStore.save(completed);
    }

    public void cancelRun(UUID runId) {
        EvalRun run = runStore.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));
        if (run.status() != EvalRunStatus.RUNNING) {
            throw new IllegalArgumentException("Only running runs can be cancelled");
        }
        runStore.save(new EvalRun(
                run.id(), run.datasetId(), run.tenantId(), run.name(),
                run.knowledgeBaseIds(), EvalRunStatus.CANCELLED,
                run.config(), run.metrics(),
                run.totalCases(), run.passedCases(), run.failedCases(),
                run.durationMs(), run.createdAt(), Instant.now()
        ));
    }

    public EvalRun getRun(UUID runId) {
        return runStore.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));
    }

    public List<EvalCaseResult> getResults(UUID runId) {
        return resultStore.findByRunId(runId);
    }

    public List<EvalRun> listRuns(String tenantId, UUID datasetId, String status,
                                   String from, String to, String sort, int page, int size) {
        return runStore.findAll(tenantId, datasetId, status, from, to, sort, page, size);
    }

    public int countRuns(String tenantId, UUID datasetId, String status, String from, String to) {
        return runStore.countAll(tenantId, datasetId, status, from, to);
    }

    public void deleteRun(UUID runId) {
        runStore.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));
        runStore.deleteById(runId);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> compareRuns(List<UUID> runIds) {
        return runIds.stream().map(id -> {
            EvalRun run = runStore.findById(id).orElse(null);
            if (run == null) return null;
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("runId", run.id().toString());
            entry.put("name", run.name());
            entry.put("config", run.config());
            entry.put("metrics", run.metrics());
            entry.put("createdAt", run.createdAt() != null ? run.createdAt().toString() : null);
            return entry;
        }).filter(Objects::nonNull).toList();
    }

    private List<Map<String, Object>> mergeRetrieved(List<Map<String, Object>> existing,
                                                       KnowledgeSearchResult result) {
        List<Map<String, Object>> merged = new ArrayList<>(existing);
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("chunkId", result.chunk().id().toString());
        entry.put("chunkIndex", result.chunk().chunkIndex());
        entry.put("documentId", result.chunk().documentId().toString());
        entry.put("score", result.score());
        entry.put("retrievalScore", result.retrievalScore());
        entry.put("rerankScore", result.rerankScore());
        entry.put("content", result.chunk().content());
        merged.add(entry);
        return merged;
    }
}
