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

    public ModelProviderController(ModelProviderService providerService) {
        this.providerService = providerService;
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

        try {
            var restClient = RestClient.builder()
                .baseUrl(trimSlash(provider.baseUrl()))
                .defaultHeader(org.springframework.http.HttpHeaders.CONTENT_TYPE, "application/json")
                .build();
            long totalMs;

            if ("rerank".equals(provider.capability())) {
                var req = Map.of("model", provider.modelName(), "query", "test", "documents", List.of("hello world"));
                var resp = restClient.post().uri("/api/rerank").body(req).retrieve().toEntity(String.class);
                totalMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
                return Map.of(
                    "success", true,
                    "response", "Rerank endpoint responded (HTTP " + resp.getStatusCode().value() + ")",
                    "totalMs", totalMs,
                    "endpoint", trimSlash(provider.baseUrl()) + "/api/rerank"
                );
            }

            if ("embedding".equals(provider.capability())) {
                var isOllama = "ollama".equals(provider.providerType());
                Object req = isOllama
                    ? Map.of("model", provider.modelName(), "input", "test")
                    : Map.of("model", provider.modelName(), "input", "test");
                var uri = isOllama ? "/api/embed" : "/v1/embeddings";
                var resp = restClient.post().uri(uri).body(req).retrieve().toEntity(String.class);
                totalMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
                return Map.of(
                    "success", true,
                    "response", "Embedding endpoint responded (HTTP " + resp.getStatusCode().value() + ")",
                    "totalMs", totalMs,
                    "endpoint", trimSlash(provider.baseUrl()) + uri
                );
            }

            // Chat test
            var requestPreview = "{\"model\":\"" + provider.modelName() + "\",\"messages\":[{\"role\":\"user\",\"content\":\"Respond with just: OK\"}],\"temperature\":0}";
            var chatResp = restClient.post().uri("/chat/completions")
                .body(Map.of("model", provider.modelName(), "messages", List.of(Map.of("role", "user", "content", "Respond with just: OK")), "temperature", 0))
                .retrieve()
                .body(Map.class);
            totalMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            String content = "OK";
            if (chatResp != null) {
                try {
                    var choices = (java.util.List<java.util.Map<String, Object>>) chatResp.get("choices");
                    if (choices != null && !choices.isEmpty()) {
                        var msg = (java.util.Map<String, Object>) choices.get(0).get("message");
                        if (msg != null && msg.get("content") != null) content = msg.get("content").toString();
                    }
                } catch (Exception ignored) {}
            }
            return Map.of(
                "success", true,
                "response", content,
                "model", provider.modelName(),
                "provider", provider.providerType(),
                "latencyMs", totalMs,
                "totalMs", totalMs,
                "endpoint", trimSlash(provider.baseUrl()) + "/chat/completions"
            );

        } catch (Exception e) {
            long totalMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            String errorMsg = e.getMessage();
            if (errorMsg != null && errorMsg.length() > 500) errorMsg = errorMsg.substring(0, 500) + "...";
            String endpoint = trimSlash(provider.baseUrl()) + "/" +
                ("rerank".equals(provider.capability()) ? "api/rerank" :
                 "embedding".equals(provider.capability()) ? ("ollama".equals(provider.providerType()) ? "api/embed" : "v1/embeddings") :
                 "chat/completions");
            return Map.of(
                "success", false, "error", errorMsg, "totalMs", totalMs,
                "endpoint", endpoint,
                "config", Map.of("provider", provider.providerType(), "baseUrl", provider.baseUrl(),
                    "model", provider.modelName(), "timeoutMs", provider.timeoutMs())
            );
        }
    }

    private String trimSlash(String url) {
        return url == null ? "" : (url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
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
