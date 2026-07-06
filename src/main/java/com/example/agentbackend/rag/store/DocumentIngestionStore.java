package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.DocumentIngestion;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentIngestionStore {

    DocumentIngestion save(DocumentIngestion ingestion);

    Optional<DocumentIngestion> findById(UUID id);

    List<DocumentIngestion> findByKnowledgeBaseId(UUID knowledgeBaseId);

    List<DocumentIngestion> findReadyByDocumentId(UUID documentId);

    void deleteById(UUID id);
}
