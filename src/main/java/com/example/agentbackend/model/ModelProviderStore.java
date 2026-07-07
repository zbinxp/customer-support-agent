package com.example.agentbackend.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ModelProviderStore {
    ModelProvider save(ModelProvider provider);
    Optional<ModelProvider> findById(UUID id);
    List<ModelProvider> findByTenantId(String tenantId);
    Optional<ModelProvider> findDefaultByCapability(String tenantId, String capability);
    void clearDefault(String tenantId, String capability);
    void deleteById(UUID id);
}
