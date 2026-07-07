package com.example.agentbackend.rag.rerank;

import com.example.agentbackend.model.ModelProvider;
import com.example.agentbackend.rag.domain.DocumentChunk;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class RerankClientFactory {

    public RerankModelClient createClient(ModelProvider provider) {
        return new DynamicRerankClient(provider);
    }

    static class DynamicRerankClient implements RerankModelClient {
        private final ModelProvider provider;
        private final RestClient restClient;

        DynamicRerankClient(ModelProvider provider) {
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
        public List<RerankResult> rerank(RerankRequest request) {
            String providerType = provider.providerType();

            // Ollama-compatible reranker (/api/rerank, requires Ollama 0.5.0+)
            if ("ollama".equals(providerType)) {
                try {
                    String query = request.rewrittenQuery() != null ? request.rewrittenQuery() : request.originalQuery();
                    List<String> documents = request.candidates().stream()
                        .map(c -> c.chunk().content())
                        .toList();

                    var body = restClient.post()
                        .uri("/api/rerank")
                        .body(new OllamaRerankReq(provider.modelName(), query, documents))
                        .retrieve()
                        .body(OllamaRerankResp.class);

                    if (body == null || body.results == null) return List.of();

                    Map<Integer, Double> scores = new HashMap<>();
                    for (var r : body.results) {
                        scores.put(r.index, r.score);
                    }

                    return request.candidates().stream()
                    .map(c -> {
                        int idx = request.candidates().indexOf(c);
                        double rerankScore = scores.getOrDefault(idx, 0.0);
                        double finalScore = rerankScore;
                        return new RerankResult(
                            c.chunk(), c.retrievalScore(), c.retrievalScore(),
                            0, 0, 0, rerankScore, finalScore,
                            "model_rerank(" + provider.modelName() + ")"
                        );
                    })
                    .sorted(Comparator.comparingDouble(RerankResult::finalScore).reversed())
                    .toList();
                } catch (Exception e) {
                    // Fallback to hybrid scoring if Ollama rerank API is unavailable
                    return new HybridRerankModelClient().rerank(request);
                }
            }

            // Fallback: use keyword hybrid scoring
            return new HybridRerankModelClient().rerank(request);
        }

        private String trimSlash(String url) {
            return url == null ? "http://localhost:11434" : (url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
        }

        private record OllamaRerankReq(String model, String query, List<String> documents) {}
        private record OllamaRerankResp(List<RerankResultItem> results) {}
        private record RerankResultItem(int index, double score) {}
    }
}
