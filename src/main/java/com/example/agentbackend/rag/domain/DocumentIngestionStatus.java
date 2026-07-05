package com.example.agentbackend.rag.domain;

public enum DocumentIngestionStatus {
    UPLOADED,
    PARSING,
    CHUNKING,
    EMBEDDING,
    READY,
    FAILED
}
