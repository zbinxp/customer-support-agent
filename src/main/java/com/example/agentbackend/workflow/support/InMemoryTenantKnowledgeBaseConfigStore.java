package com.example.agentbackend.workflow.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
@ConditionalOnProperty(
        name = "agent.store.rag",
        havingValue = "memory",
        matchIfMissing = true
)
public class InMemoryTenantKnowledgeBaseConfigStore implements TenantKnowledgeBaseConfigStore {

    private final ConcurrentMap<String, TenantKnowledgeBaseConfig> configs = new ConcurrentHashMap<>();

    @Override
    public TenantKnowledgeBaseConfig save(TenantKnowledgeBaseConfig config) {
        configs.put(key(config.tenantId(), config.purpose()), config);
        return config;
    }

    @Override
    public Optional<TenantKnowledgeBaseConfig> findEnabled(String tenantId, String purpose) {
        TenantKnowledgeBaseConfig config = configs.get(key(tenantId, purpose));
        if (config == null || !config.enabled()) {
            return Optional.empty();
        }
        return Optional.of(config);
    }

    private String key(String tenantId, String purpose) {
        return tenantId + "::" + purpose;
    }
}
