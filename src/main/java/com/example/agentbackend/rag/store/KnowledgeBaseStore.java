package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.KnowledgeBase;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KnowledgeBaseStore {

    KnowledgeBase save(KnowledgeBase knowledgeBase);

    Optional<KnowledgeBase> findById(UUID id);

    List<KnowledgeBase> findByTenantId(String tenantId);

    void deleteById(UUID id);
}
