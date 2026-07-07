package com.example.agentbackend.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/model-providers")
public class ModelProviderController {

    private final ModelProviderService providerService;
    private final ModelClientFactory clientFactory;

    public ModelProviderController(ModelProviderService providerService, ModelClientFactory clientFactory) {
        this.providerService = providerService;
        this.clientFactory = clientFactory;
    }

    @GetMapping
    public List<ModelProvider> listProviders(@RequestParam String tenantId) {
        return providerService.listProviders(tenantId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ModelProvider createProvider(@Valid @RequestBody CreateRequest req) {
        return providerService.createProvider(
            req.name(), req.capability(), req.providerType(), req.baseUrl(), req.apiKey(),
            req.modelName(), req.timeoutMs(), req.temperature(),
            req.maxTokens(), req.isDefault(), req.tenantId());
    }

    @GetMapping("/{id}")
    public ModelProvider getProvider(@PathVariable UUID id) {
        return providerService.getProvider(id);
    }

    @PutMapping("/{id}")
    public ModelProvider updateProvider(@PathVariable UUID id, @Valid @RequestBody UpdateRequest req) {
        return providerService.updateProvider(id, req.name(), req.capability(), req.baseUrl(), req.apiKey(),
            req.modelName(), req.timeoutMs(), req.temperature(), req.maxTokens(), req.isDefault());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProvider(@PathVariable UUID id) {
        providerService.deleteProvider(id);
    }

    @GetMapping("/ollama-models")
    public List<Map<String, Object>> listOllamaModels(@RequestParam String baseUrl) {
        try {
            var client = RestClient.builder().baseUrl(baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl).build();
            var resp = client.get().uri("/api/tags").retrieve().body(OllamaTagsResponse.class);
            if (resp == null || resp.models == null) return List.of();
            return resp.models.stream().map(m -> Map.<String, Object>of(
                "name", m.name, "size", m.size, "modifiedAt", m.modifiedAt
            )).toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    @PostMapping("/{id}/test")
    public Map<String, Object> testProvider(@PathVariable UUID id) {
        ModelProvider provider = providerService.getProvider(id);
        long startedAt = System.nanoTime();
        String cap = provider.capability();
        String url = provider.baseUrl();

        try {
            if ("embedding".equals(cap)) {
                var factory = new com.example.agentbackend.rag.model.EmbeddingClientFactory();
                var client = factory.createClient(provider);
                var resp = client.embed(new com.example.agentbackend.rag.model.EmbeddingRequest("test"));
                long ms = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
                return Map.of("success", true, "response", "ok (" + resp.dimensions() + "d)", "model", resp.model(),
                    "latencyMs", resp.latencyMs(), "totalMs", ms, "endpoint", url);
            }

            if ("rerank".equals(cap)) {
                var factory = new com.example.agentbackend.rag.rerank.RerankClientFactory();
                var client = factory.createClient(provider);
                var req = new com.example.agentbackend.rag.rerank.RerankRequest("test", "test", List.of(
                    new com.example.agentbackend.rag.rerank.RerankCandidate(
                        new com.example.agentbackend.rag.domain.DocumentChunk(null, null, null, null, 0, null, "hello world", 0, null, null, List.of(), 0, null, null), 0.5)
                ));
                var results = client.rerank(req);
                long ms = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
                boolean usingML = results.stream().anyMatch(r -> r.reason() != null && r.reason().contains("model_rerank"));
                return Map.of("success", true,
                    "response", results.size() + " results, top=" + (results.isEmpty() ? 0 : results.get(0).rerankScore()),
                    "mode", usingML ? "ml_rerank" : "keyword_fallback",
                    "latencyMs", ms, "totalMs", ms, "endpoint", url);
            }

            // Chat capability
            var client = clientFactory.createClient(provider);
            var response = client.chat(new ChatModelRequest(null, List.of(
                new com.example.agentbackend.domain.Message(null, null,
                    com.example.agentbackend.domain.MessageRole.USER, "Respond with just: OK", Map.of(), null)
            )));
            long totalMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            return Map.of(
                "success", true, "response", response.content(), "model", response.usage().model(),
                "provider", response.usage().provider(), "latencyMs", response.usage().latencyMs(),
                "totalMs", totalMs, "inputTokens", response.usage().inputTokens(),
                "outputTokens", response.usage().outputTokens(),
                "endpoint", url + "/chat/completions"
            );
        } catch (Exception e) {
            long totalMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            String errorMsg = e.getMessage();
            if (errorMsg != null && errorMsg.length() > 500) errorMsg = errorMsg.substring(0, 500) + "...";
            return Map.of("success", false, "error", errorMsg, "totalMs", totalMs, "endpoint", url,
                "config", Map.of("capability", cap, "provider", provider.providerType(), "baseUrl", url, "model", provider.modelName()));
        }
    }

    public record CreateRequest(
        @NotBlank String tenantId, @NotBlank String name, @NotBlank String capability,
        @NotBlank String providerType, @NotBlank String baseUrl, String apiKey,
        @NotBlank String modelName, long timeoutMs, double temperature,
        int maxTokens, boolean isDefault) {}

    public record UpdateRequest(
        String name, String capability, String baseUrl, String apiKey, String modelName,
        Long timeoutMs, Double temperature, Integer maxTokens, Boolean isDefault) {}

    private record OllamaTagsResponse(List<OllamaModel> models) {}
    private record OllamaModel(String name, long size, String modifiedAt) {}
}
