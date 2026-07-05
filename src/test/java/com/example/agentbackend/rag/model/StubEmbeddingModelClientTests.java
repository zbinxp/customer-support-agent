package com.example.agentbackend.rag.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StubEmbeddingModelClientTests {

    private final StubEmbeddingModelClient client = new StubEmbeddingModelClient();

    @Test
    void returnsDeterministicEmbeddingVector() {
        EmbeddingResponse first = client.embed(new EmbeddingRequest("same input"));
        EmbeddingResponse second = client.embed(new EmbeddingRequest("same input"));

        assertThat(first.provider()).isEqualTo("stub");
        assertThat(first.model()).isEqualTo("stub-embedding-v1");
        assertThat(first.dimensions()).isEqualTo(16);
        assertThat(first.vector()).hasSize(16);
        assertThat(first.vector()).isEqualTo(second.vector());
        assertThat(first.latencyMs()).isPositive();
    }
}
