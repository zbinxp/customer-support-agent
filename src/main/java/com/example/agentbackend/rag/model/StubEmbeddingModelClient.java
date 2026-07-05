package com.example.agentbackend.rag.model;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

@Component
@ConditionalOnProperty(
        name = "agent.model.embedding.provider",
        havingValue = "stub"
)
public class StubEmbeddingModelClient implements EmbeddingModelClient {

    private static final String PROVIDER = "stub";
    private static final String MODEL = "stub-embedding-v1";
    private static final int DIMENSIONS = 16;

    @Override
    public EmbeddingResponse embed(EmbeddingRequest request) {
        long startedAt = System.nanoTime();
        List<Double> vector = toVector(request.input());
        long latencyMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
        return new EmbeddingResponse(PROVIDER, MODEL, vector, DIMENSIONS, latencyMs);
    }

    private List<Double> toVector(String input) {
        byte[] digest = digest(input == null ? "" : input);
        List<Double> vector = new ArrayList<>(DIMENSIONS);
        for (int i = 0; i < DIMENSIONS; i++) {
            int unsigned = Byte.toUnsignedInt(digest[i]);
            vector.add((unsigned / 127.5) - 1.0);
        }
        return List.copyOf(vector);
    }

    private byte[] digest(String input) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
