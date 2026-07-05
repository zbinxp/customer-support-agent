package com.example.agentbackend.rag.eval;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.service.KnowledgeBaseService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "agent.model.embedding.provider=stub")
class RagEvaluationServiceTests {

    @Autowired
    private KnowledgeBaseService knowledgeBaseService;

    @Autowired
    private RagEvaluationService ragEvaluationService;

    @Test
    void evaluatesTopKHitRateForLabeledCases() {
        var knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-eval-a",
                "Eval KB",
                "Evaluation knowledge base",
                Map.of()
        );
        var refund = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                "tenant-eval-a",
                "Refund Policy",
                DocumentSourceType.TEXT,
                "docs/eval-refund.txt",
                "Refunds are returned to the original payment method after support approval.",
                120,
                20,
                Map.of("trusted", true)
        );
        var shipping = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                "tenant-eval-a",
                "Shipping Policy",
                DocumentSourceType.TEXT,
                "docs/eval-shipping.txt",
                "Shipping tracking becomes available after the warehouse creates the shipment.",
                120,
                20,
                Map.of("trusted", true)
        );
        knowledgeBaseService.embedDocumentChunks(refund.document().id());
        knowledgeBaseService.embedDocumentChunks(shipping.document().id());

        RagEvalReport report = ragEvaluationService.evaluate(
                knowledgeBase.id(),
                "tenant-eval-a",
                3,
                List.of(
                        new RagEvalCase("refund original payment method", refund.document().id(), 0),
                        new RagEvalCase("shipping tracking shipment", shipping.document().id(), 0)
                )
        );

        assertThat(report.totalCases()).isEqualTo(2);
        assertThat(report.topKHits()).isEqualTo(2);
        assertThat(report.topKHitRate()).isEqualTo(1.0);
        assertThat(report.failures()).isEmpty();
        assertThat(report.results())
                .allSatisfy(result -> {
                    assertThat(result.retrieved()).isNotEmpty();
                    assertThat(result.trace().rewrittenQuery()).isNotBlank();
                });
    }
}
