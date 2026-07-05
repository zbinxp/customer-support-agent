package com.example.agentbackend.rag.model;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.time.Duration;
import java.util.List;

@Component
@ConditionalOnProperty(
        name = "agent.model.embedding.provider",
        havingValue = "openai-compatible"
)
public class OpenAiCompatibleEmbeddingModelClient implements EmbeddingModelClient {

    private final EmbeddingModelProperties properties;
    private final RestClient restClient;

    public OpenAiCompatibleEmbeddingModelClient(EmbeddingModelProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(properties.getBaseUrl()))
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(requestFactory())
                .build();
    }

    @Override
    public EmbeddingResponse embed(EmbeddingRequest request) {
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new IllegalStateException("OPENAI_API_KEY is required for openai-compatible embedding provider");
        }

        long startedAt = System.nanoTime();
        OpenAiEmbeddingResponse response = restClient.post()
                .uri("/embeddings")
                .body(new OpenAiEmbeddingRequest(
                        properties.getModel(),
                        request.input(),
                        properties.getDimensions()
                ))
                .retrieve()
                .body(OpenAiEmbeddingResponse.class);

        if (response == null || response.data() == null || response.data().isEmpty()) {
            throw new IllegalStateException("Embedding API returned no embedding data");
        }

        List<Double> vector = response.data().get(0).embedding();
        long latencyMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
        return new EmbeddingResponse(
                "openai-compatible",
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
        if (properties.getProxyUrl() != null && !properties.getProxyUrl().isBlank()) {
            URI proxyUri = URI.create(properties.getProxyUrl());
            int port = proxyUri.getPort() == -1 ? 80 : proxyUri.getPort();
            factory.setProxy(new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxyUri.getHost(), port)));
        }
        return factory;
    }

    private String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "https://api.openai.com/v1";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private record OpenAiEmbeddingRequest(
            String model,
            String input,
            int dimensions
    ) {
    }

    private record OpenAiEmbeddingResponse(
            List<OpenAiEmbeddingData> data
    ) {
    }

    private record OpenAiEmbeddingData(
            List<Double> embedding
    ) {
    }
}
