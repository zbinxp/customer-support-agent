package com.example.agentbackend.rag.model;

import com.example.agentbackend.model.ModelProvider;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;

@Component
public class EmbeddingClientFactory {

    public EmbeddingModelClient createClient(ModelProvider provider) {
        return new DynamicEmbeddingClient(provider);
    }

    static class DynamicEmbeddingClient implements EmbeddingModelClient {
        private final ModelProvider provider;
        private final RestClient restClient;

        DynamicEmbeddingClient(ModelProvider provider) {
            this.provider = provider;
            var factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofMillis(provider.timeoutMs()));
            factory.setReadTimeout(Duration.ofMillis(provider.timeoutMs()));
            this.restClient = RestClient.builder()
                .baseUrl(trimSlash(provider.baseUrl()))
                .defaultHeader(org.springframework.http.HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(factory)
                .build();
        }

        @Override
        public EmbeddingResponse embed(EmbeddingRequest request) {
            long startedAt = System.nanoTime();
            String providerType = provider.providerType();

            if ("ollama".equals(providerType)) {
                var body = restClient.post()
                    .uri("/api/embed")
                    .body(new OllamaEmbedReq(provider.modelName(), request.input()))
                    .retrieve()
                    .body(OllamaEmbedResp.class);
                if (body == null || body.embeddings == null || body.embeddings.isEmpty()) {
                    throw new IllegalStateException("Ollama embedding returned no data");
                }
                List<Double> vector = body.embeddings.get(0);
                long ms = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
                return new EmbeddingResponse("ollama", provider.modelName(), vector, vector.size(), ms);
            }

            // OpenAI-compatible
            var body = restClient.post()
                .uri("/v1/embeddings")
                .body(new OpenAIEmbedReq(provider.modelName(), request.input()))
                .retrieve()
                .body(OpenAIEmbedResp.class);
            if (body == null || body.data == null || body.data.isEmpty()) {
                throw new IllegalStateException("Embedding API returned no data");
            }
            List<Double> vector = body.data.get(0).embedding;
            long ms = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            return new EmbeddingResponse(providerType, provider.modelName(), vector, vector.size(), ms);
        }

        @Override
        public List<EmbeddingResponse> embedBatch(List<String> inputs) {
            if (inputs == null || inputs.isEmpty()) {
                return List.of();
            }
            long startedAt = System.nanoTime();
            String providerType = provider.providerType();

            if ("ollama".equals(providerType)) {
                var body = restClient.post()
                    .uri("/api/embed")
                    .body(new OllamaEmbedBatchReq(provider.modelName(), inputs))
                    .retrieve()
                    .body(OllamaEmbedBatchResp.class);
                if (body == null || body.embeddings == null || body.embeddings.isEmpty()) {
                    throw new IllegalStateException("Ollama batch embedding returned no data");
                }
                long perItemMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000 / inputs.size());
                List<EmbeddingResponse> results = new java.util.ArrayList<>();
                for (List<Double> vector : body.embeddings) {
                    results.add(new EmbeddingResponse("ollama", provider.modelName(), vector, vector.size(), perItemMs));
                }
                return results;
            }

            // OpenAI-compatible
            var body = restClient.post()
                .uri("/v1/embeddings")
                .body(new OpenAIEmbedBatchReq(provider.modelName(), inputs))
                .retrieve()
                .body(OpenAIEmbedBatchResp.class);
            if (body == null || body.data == null || body.data.isEmpty()) {
                throw new IllegalStateException("Embedding API returned no batch data");
            }
            long perItemMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000 / inputs.size());
            List<EmbeddingResponse> results = new java.util.ArrayList<>();
            for (var data : body.data) {
                results.add(new EmbeddingResponse(providerType, provider.modelName(), data.embedding, data.embedding.size(), perItemMs));
            }
            return results;
        }

        private String trimSlash(String url) {
            return url == null ? "http://localhost:11434" : (url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
        }

        private record OllamaEmbedReq(String model, String input) {}
        private record OllamaEmbedResp(List<List<Double>> embeddings) {}
        private record OllamaEmbedBatchReq(String model, List<String> input) {}
        private record OllamaEmbedBatchResp(List<List<Double>> embeddings) {}
        private record OpenAIEmbedReq(String model, String input) {}
        private record OpenAIEmbedBatchReq(String model, List<String> input) {}
        private record OpenAIEmbedResp(List<EmbeddingData> data, EmbeddingUsage usage) {}
        private record OpenAIEmbedBatchResp(List<EmbeddingData> data) {}
        private record EmbeddingData(int index, List<Double> embedding) {}
        private record EmbeddingUsage(@JsonProperty("prompt_tokens") int promptTokens) {}
    }
}
