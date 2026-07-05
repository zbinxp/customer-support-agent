package com.example.agentbackend.rag.eval;

import com.example.agentbackend.rag.service.KnowledgeBaseService;
import com.example.agentbackend.rag.service.KnowledgeSearchResponse;
import com.example.agentbackend.rag.service.KnowledgeSearchResult;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class RagEvaluationService {

    private final KnowledgeBaseService knowledgeBaseService;

    public RagEvaluationService(KnowledgeBaseService knowledgeBaseService) {
        this.knowledgeBaseService = knowledgeBaseService;
    }

    public RagEvalReport evaluate(UUID knowledgeBaseId, String tenantId, int topK, List<RagEvalCase> cases) {
        if (cases == null || cases.isEmpty()) {
            throw new IllegalArgumentException("Evaluation cases must not be empty");
        }
        int limitedTopK = Math.max(1, Math.min(topK, 20));
        List<RagEvalCaseResult> results = cases.stream()
                .map(evalCase -> evaluateCase(knowledgeBaseId, tenantId, limitedTopK, evalCase))
                .toList();
        int top1Hits = (int) results.stream().filter(RagEvalCaseResult::top1Hit).count();
        int topKHits = (int) results.stream().filter(RagEvalCaseResult::topKHit).count();
        List<RagEvalCaseResult> failures = results.stream()
                .filter(result -> !result.topKHit())
                .toList();
        return new RagEvalReport(
                knowledgeBaseId,
                tenantId,
                limitedTopK,
                results.size(),
                top1Hits,
                topKHits,
                top1Hits / (double) results.size(),
                topKHits / (double) results.size(),
                results,
                failures
        );
    }

    private RagEvalCaseResult evaluateCase(UUID knowledgeBaseId, String tenantId, int topK, RagEvalCase evalCase) {
        if (evalCase.question() == null || evalCase.question().isBlank()) {
            throw new IllegalArgumentException("Evaluation question must not be blank");
        }
        if (evalCase.expectedDocumentId() == null) {
            throw new IllegalArgumentException("Expected document id is required");
        }
        KnowledgeSearchResponse searchResponse = knowledgeBaseService.searchWithTrace(
                knowledgeBaseId,
                tenantId,
                evalCase.question(),
                topK
        );
        List<KnowledgeSearchResult> retrieved = searchResponse.results();
        boolean top1Hit = !retrieved.isEmpty() && matches(retrieved.get(0), evalCase);
        boolean topKHit = retrieved.stream().anyMatch(result -> matches(result, evalCase));
        return new RagEvalCaseResult(
                evalCase.question(),
                evalCase.expectedDocumentId(),
                evalCase.expectedChunkIndex(),
                top1Hit,
                topKHit,
                retrieved,
                searchResponse.trace()
        );
    }

    private boolean matches(KnowledgeSearchResult result, RagEvalCase evalCase) {
        boolean documentMatches = evalCase.expectedDocumentId().equals(result.chunk().documentId());
        boolean chunkMatches = evalCase.expectedChunkIndex() == null
                || evalCase.expectedChunkIndex() == result.chunk().chunkIndex();
        return documentMatches && chunkMatches;
    }
}
