package com.example.agentbackend.rag.service;

import java.nio.file.Path;

public record StoredDocumentFile(
        String originalFileName,
        String contentType,
        long fileSize,
        String sha256,
        Path path,
        String storageUri
) {
}
