package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.DocumentIngestion;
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
public class InMemoryDocumentIngestionStore implements DocumentIngestionStore {

    private final ConcurrentMap<UUID, DocumentIngestion> ingestions = new ConcurrentHashMap<>();

    @Override
    public DocumentIngestion save(DocumentIngestion ingestion) {
        ingestions.put(ingestion.id(), ingestion);
        return ingestion;
    }

    @Override
    public Optional<DocumentIngestion> findById(UUID id) {
        return Optional.ofNullable(ingestions.get(id));
    }

    @Override
    public List<DocumentIngestion> findByKnowledgeBaseId(UUID knowledgeBaseId) {
        return ingestions.values().stream()
                .filter(ingestion -> knowledgeBaseId.equals(ingestion.knowledgeBaseId()))
                .sorted(Comparator.comparing(DocumentIngestion::createdAt).reversed())
                .toList();
    }
}
