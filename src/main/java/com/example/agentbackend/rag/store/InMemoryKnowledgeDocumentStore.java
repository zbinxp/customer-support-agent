package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.KnowledgeDocument;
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
public class InMemoryKnowledgeDocumentStore implements KnowledgeDocumentStore {

    private final ConcurrentMap<UUID, KnowledgeDocument> documents = new ConcurrentHashMap<>();

    @Override
    public KnowledgeDocument save(KnowledgeDocument document) {
        documents.put(document.id(), document);
        return document;
    }

    @Override
    public List<KnowledgeDocument> findByKnowledgeBaseId(UUID knowledgeBaseId) {
        return documents.values().stream()
                .filter(document -> knowledgeBaseId.equals(document.knowledgeBaseId()))
                .sorted(Comparator.comparing(KnowledgeDocument::createdAt))
                .toList();
    }

    @Override
    public Optional<KnowledgeDocument> findById(UUID id) {
        return Optional.ofNullable(documents.get(id));
    }
}
