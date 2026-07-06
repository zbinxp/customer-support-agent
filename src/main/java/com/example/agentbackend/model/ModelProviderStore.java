package com.example.agentbackend.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ModelProviderStore {
    ModelProvider save(ModelProvider provider);
    Optional<ModelProvider> findById(UUID id);
    List<ModelProvider> findByTenantId(String tenantId);
    Optional<ModelProvider> findDefaultByTenantId(String tenantId);
    Optional<ModelProvider> findDefaultByTenantIdAndCapability(String tenantId, String capability);
    void clearDefault(String tenantId);
    void deleteById(UUID id);
}
