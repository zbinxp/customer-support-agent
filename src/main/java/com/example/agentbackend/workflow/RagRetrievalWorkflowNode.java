package com.example.agentbackend.workflow;

import com.example.agentbackend.rag.service.KnowledgeBaseService;
import com.example.agentbackend.rag.service.KnowledgeSearchResponse;
import com.example.agentbackend.rag.service.KnowledgeSearchResult;
import com.example.agentbackend.rag.service.KnowledgeSearchTrace;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class RagRetrievalWorkflowNode implements WorkflowNode {

    private final KnowledgeBaseService knowledgeBaseService;

    public RagRetrievalWorkflowNode(KnowledgeBaseService knowledgeBaseService) {
        this.knowledgeBaseService = knowledgeBaseService;
    }

    @Override
    public String name() {
        return "rag_retrieval";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        long startedAt = System.nanoTime();
        UUID knowledgeBaseId = UUID.fromString(context.inputString("knowledgeBaseId"));
        String query = context.inputString("query").trim();
        int topK = topK(context.input().get("topK"));

        KnowledgeSearchResponse response = knowledgeBaseService.searchWithTrace(
                knowledgeBaseId,
                context.tenantId(),
                query,
                topK
        );

        Map<String, Object> output = Map.of(
                "knowledgeBaseId", knowledgeBaseId.toString(),
                "query", query,
                "topK", topK,
                "resultCount", response.results().size(),
                "results", resultMetadata(response.results()),
                "trace", traceMetadata(response.trace())
        );
        return new WorkflowNodeResult(
                name(),
                "SUCCEEDED",
                Map.of("knowledgeBaseId", knowledgeBaseId.toString(), "query", query, "topK", topK),
                output,
                Map.of(
                        "ragResults", response.results(),
                        "ragTrace", response.trace()
                ),
                elapsed(startedAt)
        );
    }

    private int topK(Object value) {
        if (value == null) {
            return 3;
        }
        if (value instanceof Number number) {
            return Math.max(1, number.intValue());
        }
        try {
            return Math.max(1, Integer.parseInt(value.toString()));
        } catch (NumberFormatException exception) {
            return 3;
        }
    }

    private List<Map<String, Object>> resultMetadata(List<KnowledgeSearchResult> results) {
        return results.stream()
                .map(result -> Map.<String, Object>of(
                        "documentId", result.chunk().documentId().toString(),
                        "chunkIndex", result.chunk().chunkIndex(),
                        "sectionTitle", result.chunk().sectionTitle() == null ? "" : result.chunk().sectionTitle(),
                        "score", result.score(),
                        "retrievalScore", result.retrievalScore(),
                        "rerankScore", result.rerankScore()
                ))
                .toList();
    }

    private Map<String, Object> traceMetadata(KnowledgeSearchTrace trace) {
        return Map.of(
                "originalQuery", trace.originalQuery(),
                "rewrittenQuery", trace.rewrittenQuery(),
                "rewrittenQueries", trace.rewrittenQueries(),
                "rewriteStrategy", trace.rewriteStrategy(),
                "rewriteReason", trace.rewriteReason(),
                "intents", trace.intents(),
                "matchedRules", trace.matchedRules()
        );
    }

    private long elapsed(long startedAt) {
        return Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
    }
}
