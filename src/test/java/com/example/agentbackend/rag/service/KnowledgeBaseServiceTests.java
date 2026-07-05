package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.domain.DocumentStatus;
import com.example.agentbackend.rag.domain.ChunkEmbeddingStatus;
import com.example.agentbackend.rag.domain.KnowledgeBase;
import com.example.agentbackend.rag.domain.KnowledgeDocument;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "agent.model.embedding.provider=stub")
class KnowledgeBaseServiceTests {

    @Autowired
    private KnowledgeBaseService knowledgeBaseService;

    @Test
    void createsAndListsKnowledgeBaseByTenant() {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-a",
                "Support KB",
                "Customer support knowledge base",
                Map.of("domain", "support")
        );

        assertThat(knowledgeBase.id()).isNotNull();
        assertThat(knowledgeBase.tenantId()).isEqualTo("tenant-rag-a");
        assertThat(knowledgeBase.metadata()).containsEntry("domain", "support");
        assertThat(knowledgeBaseService.listKnowledgeBases("tenant-rag-a"))
                .extracting(KnowledgeBase::id)
                .contains(knowledgeBase.id());
    }

    @Test
    void registersDocumentForKnowledgeBase() {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-b",
                "Product KB",
                "Product documents",
                Map.of()
        );

        KnowledgeDocument document = knowledgeBaseService.registerDocument(
                knowledgeBase.id(),
                "tenant-rag-b",
                "Return Policy",
                DocumentSourceType.MARKDOWN,
                "docs/return-policy.md",
                Map.of("owner", "support")
        );

        assertThat(document.knowledgeBaseId()).isEqualTo(knowledgeBase.id());
        assertThat(document.status()).isEqualTo(DocumentStatus.PENDING_PARSE);
        assertThat(document.metadata()).containsEntry("owner", "support");
        assertThat(knowledgeBaseService.listDocuments(knowledgeBase.id()))
                .extracting(KnowledgeDocument::id)
                .containsExactly(document.id());
    }

    @Test
    void rejectsCrossTenantDocumentRegistration() {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-c",
                "Internal KB",
                "Internal documents",
                Map.of()
        );

        assertThatThrownBy(() -> knowledgeBaseService.registerDocument(
                knowledgeBase.id(),
                "other-tenant",
                "Private Doc",
                DocumentSourceType.TEXT,
                null,
                Map.of()
        ))
                .isInstanceOf(KnowledgeBaseNotFoundException.class)
                .hasMessageContaining(knowledgeBase.id().toString());
    }

    @Test
    void rejectsMissingKnowledgeBase() {
        UUID missingId = UUID.randomUUID();

        assertThatThrownBy(() -> knowledgeBaseService.registerDocument(
                missingId,
                "tenant-rag-d",
                "Missing KB Doc",
                DocumentSourceType.TEXT,
                null,
                Map.of()
        ))
                .isInstanceOf(KnowledgeBaseNotFoundException.class)
                .hasMessageContaining(missingId.toString());
    }

    @Test
    void importsMarkdownDocumentAndCreatesChunks() {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-e",
                "Policy KB",
                "Policy documents",
                Map.of()
        );

        var result = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                "tenant-rag-e",
                "Shipping Policy",
                DocumentSourceType.MARKDOWN,
                "docs/shipping.md",
                """
                        # Shipping Policy
                        Standard shipping takes three to five business days. Expedited shipping takes one to two business days.
                        Customers receive tracking information after the warehouse creates the shipment.

                        ## Delays
                        Weather and address verification can delay shipment.
                        """,
                100,
                20,
                Map.of("owner", "support")
        );

        assertThat(result.document().status()).isEqualTo(DocumentStatus.CHUNKED);
        assertThat(result.chunks()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(result.chunks())
                .extracting(chunk -> chunk.chunkIndex())
                .containsExactlyElementsOf(java.util.stream.IntStream.range(0, result.chunks().size()).boxed().toList());
        assertThat(result.chunks())
                .allSatisfy(chunk -> {
                    assertThat(chunk.documentId()).isEqualTo(result.document().id());
                    assertThat(chunk.knowledgeBaseId()).isEqualTo(knowledgeBase.id());
                    assertThat(chunk.embeddingStatus()).isEqualTo(ChunkEmbeddingStatus.PENDING);
                    assertThat(chunk.embedding()).isEmpty();
                    assertThat(chunk.embeddingLatencyMs()).isZero();
                    assertThat(chunk.tokenCount()).isPositive();
                });
        assertThat(result.chunks())
                .extracting(chunk -> chunk.sectionTitle())
                .contains("Shipping Policy", "Delays");
        assertThat(knowledgeBaseService.listChunks(result.document().id()))
                .extracting(chunk -> chunk.id())
                .containsExactlyElementsOf(result.chunks().stream().map(chunk -> chunk.id()).toList());
    }

    @Test
    void embedsImportedDocumentChunks() {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-f",
                "Embedding KB",
                "Embedding documents",
                Map.of()
        );
        var imported = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                "tenant-rag-f",
                "Refund Policy",
                DocumentSourceType.MARKDOWN,
                "docs/refund.md",
                """
                        # Refund Policy
                        Refunds are reviewed by the support team. Approved refunds are returned to the original payment method.
                        """,
                80,
                10,
                Map.of()
        );

        var result = knowledgeBaseService.embedDocumentChunks(imported.document().id());
        var chunks = knowledgeBaseService.listChunks(imported.document().id());
        var documents = knowledgeBaseService.listDocuments(knowledgeBase.id());

        assertThat(result.documentId()).isEqualTo(imported.document().id());
        assertThat(result.embeddedChunks()).isEqualTo(imported.chunks().size());
        assertThat(result.embeddingModel()).isEqualTo("stub-embedding-v1");
        assertThat(result.totalLatencyMs()).isPositive();
        assertThat(chunks)
                .allSatisfy(chunk -> {
                    assertThat(chunk.embeddingStatus()).isEqualTo(ChunkEmbeddingStatus.EMBEDDED);
                    assertThat(chunk.embeddingModel()).isEqualTo("stub-embedding-v1");
                    assertThat(chunk.embedding()).hasSize(16);
                    assertThat(chunk.embeddingLatencyMs()).isPositive();
                });
        assertThat(documents)
                .filteredOn(document -> document.id().equals(imported.document().id()))
                .singleElement()
                .satisfies(document -> assertThat(document.status()).isEqualTo(DocumentStatus.EMBEDDED));
    }

    @Test
    void searchesEmbeddedChunksByTenantKnowledgeBaseAndScore() {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-g",
                "Search KB",
                "Search documents",
                Map.of()
        );
        var refund = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                "tenant-rag-g",
                "Refund Search Policy",
                DocumentSourceType.TEXT,
                "docs/refund-search.txt",
                "refund payment method",
                100,
                10,
                Map.of()
        );
        var shipping = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                "tenant-rag-g",
                "Shipping Search Policy",
                DocumentSourceType.TEXT,
                "docs/shipping-search.txt",
                "warehouse shipping tracking",
                100,
                10,
                Map.of()
        );

        knowledgeBaseService.embedDocumentChunks(refund.document().id());
        knowledgeBaseService.embedDocumentChunks(shipping.document().id());

        var response = knowledgeBaseService.searchWithTrace(knowledgeBase.id(), "tenant-rag-g", "refund payment method", 1);
        var results = response.results();

        assertThat(results).hasSize(1);
        assertThat(results.get(0).chunk().documentId()).isEqualTo(refund.document().id());
        assertThat(results.get(0).chunk().embeddingStatus()).isEqualTo(ChunkEmbeddingStatus.EMBEDDED);
        assertThat(results.get(0).rerankScore()).isGreaterThan(0);
        assertThat(results.get(0).score()).isGreaterThan(0);
        assertThat(response.trace().originalQuery()).isEqualTo("refund payment method");
        assertThat(response.trace().rewrittenQuery()).contains("return");
        assertThat(response.trace().rewrittenQueries()).hasSizeGreaterThan(1);
        assertThat(response.trace().intents()).contains("REFUND_PAYMENT");
        assertThat(response.trace().matchedRules()).contains("refund-payment");
        assertThat(response.trace().recallBeforeRerank()).hasSizeGreaterThanOrEqualTo(1);
        assertThat(response.trace().reranked()).hasSizeGreaterThanOrEqualTo(1);
        assertThatThrownBy(() -> knowledgeBaseService.search(knowledgeBase.id(), "other-tenant", "refund", 5))
                .isInstanceOf(KnowledgeBaseNotFoundException.class);
    }
}
