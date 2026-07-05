package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentChunk;
import com.example.agentbackend.rag.domain.KnowledgeDocument;

import java.util.List;

public record DocumentImportResult(
        KnowledgeDocument document,
        List<DocumentChunk> chunks
) {
}
