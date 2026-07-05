package com.example.agentbackend.rag.rerank;

import com.example.agentbackend.rag.domain.ChunkEmbeddingStatus;
import com.example.agentbackend.rag.domain.DocumentChunk;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class HybridRerankModelClientTests {

    private final HybridRerankModelClient reranker = new HybridRerankModelClient();

    @Test
    void combinesVectorKeywordTitleAndMetadataSignals() {
        DocumentChunk strongBusinessMatch = chunk(
                "Refund Policy",
                "Refunds are returned to the original payment method after support approval.",
                Map.of("trusted", true, "sourceType", "TEXT")
        );
        DocumentChunk vectorOnlyMatch = chunk(
                "Payment Options",
                "Customers can change payment method before checkout.",
                Map.of()
        );

        List<RerankResult> results = reranker.rerank(new RerankRequest(
                "refund payment method",
                "refund payment method refund return payment",
                List.of(
                        new RerankCandidate(vectorOnlyMatch, 0.70),
                        new RerankCandidate(strongBusinessMatch, 0.50)
                )
        ));

        assertThat(results.get(0).chunk()).isEqualTo(strongBusinessMatch);
        assertThat(results.get(0).keywordOverlap()).isGreaterThan(0);
        assertThat(results.get(0).titleBoost()).isGreaterThan(0);
        assertThat(results.get(0).metadataBoost()).isEqualTo(1.0);
        assertThat(results.get(0).finalScore()).isGreaterThan(results.get(1).finalScore());
        assertThat(results.get(0).reason()).contains("hybrid");
    }

    private DocumentChunk chunk(String sectionTitle, String content, Map<String, Object> metadata) {
        return new DocumentChunk(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "tenant-test",
                0,
                sectionTitle,
                content,
                10,
                "test-embedding",
                ChunkEmbeddingStatus.EMBEDDED,
                List.of(0.1, 0.2),
                1,
                metadata,
                Instant.now()
        );
    }
}
