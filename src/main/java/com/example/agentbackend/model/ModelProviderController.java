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
        String requestPreview = "{\"model\":\"" + provider.modelName() + "\",\"messages\":[{\"role\":\"user\",\"content\":\"Respond with just: OK\"}],\"temperature\":0}";
        try {
            var client = clientFactory.createClient(provider);
            var response = client.chat(new ChatModelRequest(null, List.of(
                new com.example.agentbackend.domain.Message(null, null,
                    com.example.agentbackend.domain.MessageRole.USER, "Respond with just: OK", Map.of(), null)
            )));
            long totalMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            return Map.of(
                "success", true,
                "response", response.content(),
                "model", response.usage().model(),
                "provider", response.usage().provider(),
                "latencyMs", response.usage().latencyMs(),
                "totalMs", totalMs,
                "inputTokens", response.usage().inputTokens(),
                "outputTokens", response.usage().outputTokens(),
                "request", requestPreview,
                "endpoint", provider.baseUrl() + "/chat/completions"
            );
        } catch (Exception e) {
            long totalMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            String errorMsg = e.getMessage();
            if (errorMsg != null && errorMsg.length() > 500) {
                errorMsg = errorMsg.substring(0, 500) + "...";
            }
            return Map.of(
                "success", false,
                "error", errorMsg,
                "totalMs", totalMs,
                "request", requestPreview,
                "endpoint", provider.baseUrl() + "/chat/completions",
                "config", Map.of(
                    "provider", provider.providerType(),
                    "baseUrl", provider.baseUrl(),
                    "model", provider.modelName(),
                    "timeoutMs", provider.timeoutMs()
                )
            );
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
