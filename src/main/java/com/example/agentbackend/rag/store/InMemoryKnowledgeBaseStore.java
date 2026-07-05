package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.KnowledgeBase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
@ConditionalOnProperty(name = "agent.store.rag", havingValue = "memory", matchIfMissing = true)
public class InMemoryKnowledgeBaseStore implements KnowledgeBaseStore {

    private final ConcurrentMap<UUID, KnowledgeBase> knowledgeBases = new ConcurrentHashMap<>();

    @Override
    public KnowledgeBase save(KnowledgeBase knowledgeBase) {
        knowledgeBases.put(knowledgeBase.id(), knowledgeBase);
        return knowledgeBase;
    }

    @Override
    public Optional<KnowledgeBase> findById(UUID id) {
        return Optional.ofNullable(knowledgeBases.get(id));
    }

    @Override
    public List<KnowledgeBase> findByTenantId(String tenantId) {
        return knowledgeBases.values().stream()
                .filter(knowledgeBase -> tenantId.equals(knowledgeBase.tenantId()))
                .sorted(Comparator.comparing(KnowledgeBase::createdAt))
                .toList();
    }
}
