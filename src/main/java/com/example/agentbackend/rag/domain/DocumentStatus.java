package com.example.agentbackend.rag.domain;

public enum DocumentStatus {
    PENDING_PARSE,
    PARSED,
    CHUNKED,
    EMBEDDED,
    FAILED
}
