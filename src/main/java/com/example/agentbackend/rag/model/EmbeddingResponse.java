package com.example.agentbackend.rag.model;

import java.util.List;

public record EmbeddingResponse(
        String provider,
        String model,
        List<Double> vector,
        int dimensions,
        long latencyMs
) {
}
