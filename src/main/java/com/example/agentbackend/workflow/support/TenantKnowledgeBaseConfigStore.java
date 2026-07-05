package com.example.agentbackend.workflow.support;

import java.util.Optional;

public interface TenantKnowledgeBaseConfigStore {
    TenantKnowledgeBaseConfig save(TenantKnowledgeBaseConfig config);

    Optional<TenantKnowledgeBaseConfig> findEnabled(String tenantId, String purpose);
}
