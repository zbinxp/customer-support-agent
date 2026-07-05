package com.example.agentbackend.rag.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentChunkerTests {

    private final DocumentChunker chunker = new DocumentChunker();

    @Test
    void chunksMarkdownBySectionAndOverlap() {
        String content = """
                # Return Policy
                Customers can request a return within seven days after delivery. The item must be unused and include the original packaging.
                Refunds are reviewed by the support team before being issued.

                ## Exceptions
                Digital goods and custom orders are not eligible for return unless there is a quality issue.
                """;

        var chunks = chunker.chunk(content, 90, 20);

        assertThat(chunks).hasSizeGreaterThanOrEqualTo(3);
        assertThat(chunks)
                .extracting(DocumentChunker.ChunkDraft::sectionTitle)
                .contains("Return Policy", "Exceptions");
        assertThat(chunks.get(0).content()).contains("Customers can request");
        assertThat(chunks.get(0).tokenCount()).isPositive();
    }

    @Test
    void rejectsInvalidOverlap() {
        assertThatThrownBy(() -> chunker.chunk("hello world", 10, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("overlap");
    }
}
