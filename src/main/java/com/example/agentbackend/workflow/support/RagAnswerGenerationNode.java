package com.example.agentbackend.workflow.support;

import com.example.agentbackend.rag.service.KnowledgeSearchResult;
import com.example.agentbackend.workflow.WorkflowContext;
import com.example.agentbackend.workflow.WorkflowNode;
import com.example.agentbackend.workflow.WorkflowNodeResult;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class RagAnswerGenerationNode implements WorkflowNode {
    @Override
    public String name() {
        return "rag_answer_generation";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        long startedAt = System.nanoTime();
        @SuppressWarnings("unchecked")
        List<KnowledgeSearchResult> results = (List<KnowledgeSearchResult>) context.facts().getOrDefault("ragResults", List.of());
        String answer = results.isEmpty()
                ? "没有在政策知识库中找到足够相关的内容。"
                : "根据政策知识库：" + results.get(0).chunk().content();
        List<Map<String, Object>> citations = results.stream()
                .map(result -> Map.<String, Object>of(
                        "documentId", result.chunk().documentId().toString(),
                        "chunkIndex", result.chunk().chunkIndex(),
                        "sectionTitle", result.chunk().sectionTitle() == null ? "" : result.chunk().sectionTitle(),
                        "score", result.score()
                ))
                .toList();
        return new WorkflowNodeResult(
                name(),
                "SUCCEEDED",
                Map.of(),
                Map.of("answer", answer, "citations", citations),
                Map.of("finalAnswer", answer, "citations", citations),
                Math.max(1, (System.nanoTime() - startedAt) / 1_000_000)
        );
    }
}
