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
    void cjkContentGeneratesBigramTermsAndNonZeroOverlap() {
        DocumentChunk freshReturnRelevant = chunk(
                "生鲜退换货规则",
                "如果您购买的生鲜产品在配送后发现有质量问题，请在24小时内联系客服办理退换货。生鲜类商品不支持无理由退货。",
                Map.of()
        );
        DocumentChunk electronicsReturn = chunk(
                "电子产品退换货规定",
                "电子产品自购买之日起7日内出现性能故障，可联系客服办理退货。",
                Map.of()
        );
        DocumentChunk freshReturnTitleOnly = chunk(
                "生鲜退换货规则",
                "",
                Map.of()
        );

        List<RerankResult> results = reranker.rerank(new RerankRequest(
                "生鲜产品如何退货",
                "生鲜产品如何退货",
                List.of(
                        new RerankCandidate(electronicsReturn, 0.80),
                        new RerankCandidate(freshReturnRelevant, 0.75),
                        new RerankCandidate(freshReturnTitleOnly, 0.82)
                )
        ));

        // The content-rich fresh return chunk should have keyword overlap > 0
        assertThat(results.get(0).keywordOverlap()).isGreaterThan(0);
        assertThat(results.get(0).titleBoost()).isGreaterThan(0);
        // The best match (content-rich + high keyword overlap) should be ranked first
        assertThat(results.get(0).chunk()).isEqualTo(freshReturnRelevant);
    }

    @Test
    void cjkMixWithEnglishRewrittenQueryProducesNonZeroOverlap() {
        DocumentChunk contentRich = chunk(
                "生鲜退换货规则",
                "如果您购买的生鲜产品在配送后发现有质量问题，请在24小时内联系客服办理退换货。生鲜类商品不支持无理由退货。",
                Map.of("sourceType", "MARKDOWN")
        );
        DocumentChunk differentTopic = chunk(
                "非生鲜商品退换货规则",
                "非生鲜商品（如电子产品、日用品）自购买之日起7日内出现质量问题，可联系客服办理退货。",
                Map.of("sourceType", "MARKDOWN")
        );
        DocumentChunk emptyContent = chunk(
                "生鲜退换货规则",
                "",
                Map.of("sourceType", "MARKDOWN")
        );

        List<RerankResult> results = reranker.rerank(new RerankRequest(
                "生鲜产品如何退货",             // originalQuery (Chinese)
                "fresh produce return policy",  // rewrittenQuery (English)
                List.of(
                        new RerankCandidate(emptyContent, 0.82),
                        new RerankCandidate(contentRich, 0.75),
                        new RerankCandidate(differentTopic, 0.78)
                )
        ));

        // Content-rich chunk should have keyword overlap from original Chinese query
        assertThat(results.get(0).keywordOverlap()).isGreaterThan(0);
        assertThat(results.get(0).titleBoost()).isGreaterThan(0);
        // Empty-content chunk should have 0 keyword overlap but non-zero title boost
        RerankResult emptyResult = results.stream()
                .filter(r -> r.chunk().content().isEmpty())
                .findFirst().orElseThrow();
        assertThat(emptyResult.keywordOverlap()).isEqualTo(0);
        assertThat(emptyResult.titleBoost()).isGreaterThan(0);
        assertThat(emptyResult.metadataBoost()).isEqualTo(0.3);
        // The content-rich fresh-return chunk should rank first
        assertThat(results.get(0).chunk()).isEqualTo(contentRich);
    }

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
                null,
                null,
                null,
                Instant.now()
        );
    }
}
