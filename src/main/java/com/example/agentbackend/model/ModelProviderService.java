package com.example.agentbackend.model;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ModelProviderService {

    private final ModelProviderStore store;

    public ModelProviderService(ModelProviderStore store) {
        this.store = store;
    }

    public List<ModelProvider> listProviders(String tenantId) {
        return store.findByTenantId(tenantId);
    }

    public ModelProvider getProvider(UUID id) {
        return store.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("Model provider not found: " + id));
    }

    @Transactional
    public ModelProvider createProvider(String name, String capability, String providerType, String baseUrl, String apiKey,
                                         String modelName, long timeoutMs, double temperature,
                                         int maxTokens, boolean isDefault, String tenantId) {
        if (isDefault) store.clearDefault(tenantId, capability);
        Instant now = Instant.now();
        return store.save(new ModelProvider(UUID.randomUUID(), name, capability, providerType, baseUrl, apiKey,
            modelName, timeoutMs, temperature, maxTokens, isDefault, tenantId, now, now));
    }

    @Transactional
    public ModelProvider updateProvider(UUID id, String name, String capability, String baseUrl, String apiKey,
                                         String modelName, long timeoutMs, double temperature,
                                         int maxTokens, boolean isDefault) {
        ModelProvider existing = store.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("Model provider not found: " + id));
        if (isDefault) store.clearDefault(existing.tenantId(), existing.capability());
        Instant now = Instant.now();
        return store.save(new ModelProvider(id, name == null ? existing.name() : name,
            capability == null ? existing.capability() : capability,
            existing.providerType(), baseUrl == null ? existing.baseUrl() : baseUrl,
            apiKey == null ? existing.apiKey() : apiKey,
            modelName == null ? existing.modelName() : modelName,
            timeoutMs, temperature, maxTokens, isDefault, existing.tenantId(),
            existing.createdAt(), now));
    }

    @Transactional
    public void deleteProvider(UUID id) {
        store.findById(id).orElseThrow(() -> new IllegalArgumentException("Model provider not found: " + id));
        store.deleteById(id);
    }

    public java.util.Optional<ModelProvider> getDefaultByCapability(String tenantId, String capability) {
        return store.findDefaultByCapability(tenantId, capability)
            .or(() -> store.findByTenantId(tenantId).stream()
                .filter(p -> capability.equals(p.capability()))
                .findFirst());
    }
}
