package com.example.agentbackend.rag.model;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;

@Component
@ConditionalOnProperty(
        name = "agent.model.embedding.provider",
        havingValue = "ollama",
        matchIfMissing = true
)
public class OllamaEmbeddingModelClient implements EmbeddingModelClient {

    private final EmbeddingModelProperties properties;
    private final RestClient restClient;

    public OllamaEmbeddingModelClient(EmbeddingModelProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(properties.getBaseUrl()))
                .defaultHeader(org.springframework.http.HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(requestFactory())
                .build();
    }

    @Override
    public EmbeddingResponse embed(EmbeddingRequest request) {
        long startedAt = System.nanoTime();
        OllamaEmbedResponse response = restClient.post()
                .uri("/api/embed")
                .body(new OllamaEmbedRequest(properties.getModel(), request.input()))
                .retrieve()
                .body(OllamaEmbedResponse.class);

        if (response == null || response.embeddings() == null || response.embeddings().isEmpty()) {
            throw new IllegalStateException("Ollama embedding API returned no embedding data");
        }

        List<Double> vector = response.embeddings().get(0);
        long latencyMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
        return new EmbeddingResponse(
                "ollama",
                properties.getModel(),
                vector,
                vector.size(),
                latencyMs
        );
    }

    private org.springframework.http.client.ClientHttpRequestFactory requestFactory() {
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(properties.getTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(properties.getTimeoutMs()));
        return factory;
    }

    private String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "http://localhost:11434";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private record OllamaEmbedRequest(
            String model,
            String input
    ) {
    }

    private record OllamaEmbedResponse(
            String model,
            List<List<Double>> embeddings
    ) {
    }
}
