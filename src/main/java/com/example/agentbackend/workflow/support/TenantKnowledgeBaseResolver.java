package com.example.agentbackend.workflow.support;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class TenantKnowledgeBaseResolver {

    public static final String POLICY_QA_PURPOSE = "POLICY_QA";
    private static final String DEFAULT_TENANT = "default";

    private final TenantKnowledgeBaseConfigStore store;

    public TenantKnowledgeBaseResolver(TenantKnowledgeBaseConfigStore store) {
        this.store = store;
    }

    public Optional<UUID> resolvePolicyKnowledgeBaseId(String tenantId, Map<String, Object> slots) {
        UUID slotValue = parseUuid(slots == null ? null : slots.get("knowledgeBaseId"));
        if (slotValue != null) {
            return Optional.of(slotValue);
        }
        return store.findEnabled(tenantId, POLICY_QA_PURPOSE)
                .map(TenantKnowledgeBaseConfig::knowledgeBaseId)
                .or(() -> store.findEnabled(DEFAULT_TENANT, POLICY_QA_PURPOSE)
                        .map(TenantKnowledgeBaseConfig::knowledgeBaseId));
    }

    private UUID parseUuid(Object value) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        if (value instanceof UUID uuid) {
            return uuid;
        }
        return UUID.fromString(value.toString());
    }
}
