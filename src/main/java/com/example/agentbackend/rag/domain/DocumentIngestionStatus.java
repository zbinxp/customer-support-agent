package com.example.agentbackend.rag.domain;

public enum DocumentIngestionStatus {
    UPLOADING,
    UPLOADED,
    PARSING,
    CHUNKING,
    EMBEDDING,
    READY,
    FAILED
}
