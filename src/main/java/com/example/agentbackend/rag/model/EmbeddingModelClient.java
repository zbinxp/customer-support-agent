package com.example.agentbackend.rag.model;

public interface EmbeddingModelClient {
    EmbeddingResponse embed(EmbeddingRequest request);
}
