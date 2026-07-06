package com.example.agentbackend.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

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
            req.name(), req.providerType(), req.baseUrl(), req.apiKey(),
            req.modelName(), req.timeoutMs(), req.temperature(),
            req.maxTokens(), req.isDefault(), req.tenantId());
    }

    @GetMapping("/{id}")
    public ModelProvider getProvider(@PathVariable UUID id) {
        return providerService.getProvider(id);
    }

    @PutMapping("/{id}")
    public ModelProvider updateProvider(@PathVariable UUID id, @Valid @RequestBody UpdateRequest req) {
        return providerService.updateProvider(id, req.name(), req.baseUrl(), req.apiKey(),
            req.modelName(), req.timeoutMs(), req.temperature(), req.maxTokens(), req.isDefault());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProvider(@PathVariable UUID id) {
        providerService.deleteProvider(id);
    }

    @PostMapping("/{id}/test")
    public Map<String, Object> testProvider(@PathVariable UUID id) {
        ModelProvider provider = providerService.getProvider(id);
        try {
            var client = clientFactory.createClient(provider);
            var response = client.chat(new ChatModelRequest(null, List.of(
                new com.example.agentbackend.domain.Message(null, null,
                    com.example.agentbackend.domain.MessageRole.USER, "Respond with just: OK", Map.of(), null)
            )));
            return Map.of("success", true, "response", response.content(), "latencyMs", response.usage().latencyMs());
        } catch (Exception e) {
            return Map.of("success", false, "error", e.getMessage());
        }
    }

    public record CreateRequest(
        @NotBlank String tenantId, @NotBlank String name, @NotBlank String providerType,
        @NotBlank String baseUrl, String apiKey, @NotBlank String modelName,
        long timeoutMs, double temperature, int maxTokens, boolean isDefault) {}

    public record UpdateRequest(
        String name, String baseUrl, String apiKey, String modelName,
        Long timeoutMs, Double temperature, Integer maxTokens, Boolean isDefault) {}
}
