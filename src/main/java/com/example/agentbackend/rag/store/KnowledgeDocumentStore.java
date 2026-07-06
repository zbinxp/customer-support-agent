package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.KnowledgeDocument;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KnowledgeDocumentStore {

    KnowledgeDocument save(KnowledgeDocument document);

    List<KnowledgeDocument> findByKnowledgeBaseId(UUID knowledgeBaseId);

    Optional<KnowledgeDocument> findById(UUID id);

    void deleteById(UUID id);
}
