package com.example.agentbackend.rag.model;

import java.util.List;

public interface EmbeddingModelClient {

    EmbeddingResponse embed(EmbeddingRequest request);

    /** Batch embed multiple inputs. Default implementation calls embed() per input. */
    default List<EmbeddingResponse> embedBatch(List<String> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        return inputs.stream()
                .map(input -> embed(new EmbeddingRequest(input)))
                .toList();
    }
}
