package com.example.agentbackend.rag.service;

import java.util.UUID;

public class KnowledgeBaseNotFoundException extends RuntimeException {

    public KnowledgeBaseNotFoundException(UUID knowledgeBaseId) {
        super("Knowledge base not found: " + knowledgeBaseId);
    }
}
