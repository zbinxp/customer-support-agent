package com.example.agentbackend.workflow;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.service.KnowledgeBaseService;
import com.example.agentbackend.rag.service.KnowledgeSearchResult;
import com.example.agentbackend.rag.service.KnowledgeSearchTrace;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "agent.model.embedding.provider=stub")
class RagRetrievalWorkflowNodeTests {

    @Autowired
    private KnowledgeBaseService knowledgeBaseService;

    @Autowired
    private RagRetrievalWorkflowNode node;

    @Test
    void retrievesRagContextAsWorkflowNodeFacts() {
        var knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-workflow-a",
                "Workflow RAG KB",
                "RAG workflow node test",
                Map.of()
        );
        var imported = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                "tenant-rag-workflow-a",
                "Refund Workflow Policy",
                DocumentSourceType.TEXT,
                "docs/workflow-refund.txt",
                "Refunds are returned to the original payment method after approval.",
                120,
                20,
                Map.of("trusted", true)
        );
        knowledgeBaseService.embedDocumentChunks(imported.document().id());

        WorkflowNodeResult result = node.execute(new WorkflowContext(
                UUID.randomUUID(),
                "tenant-rag-workflow-a",
                "user-1",
                Set.of(),
                Map.of(
                        "knowledgeBaseId", knowledgeBase.id().toString(),
                        "query", "refund original payment method",
                        "topK", 2
                ),
                Map.of()
        ));

        assertThat(result.nodeName()).isEqualTo("rag_retrieval");
        assertThat(result.status()).isEqualTo("SUCCEEDED");
        assertThat(result.output()).containsEntry("resultCount", 1);
        assertThat(result.facts()).containsKeys("ragResults", "ragTrace");
        @SuppressWarnings("unchecked")
        List<KnowledgeSearchResult> results = (List<KnowledgeSearchResult>) result.facts().get("ragResults");
        KnowledgeSearchTrace trace = (KnowledgeSearchTrace) result.facts().get("ragTrace");
        assertThat(results).hasSize(1);
        assertThat(results.get(0).chunk().documentId()).isEqualTo(imported.document().id());
        assertThat(trace.originalQuery()).isEqualTo("refund original payment method");
        assertThat(trace.matchedRules()).contains("refund-payment");
    }
}
