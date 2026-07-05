package com.example.agentbackend.rag.service;

public interface DocumentTextExtractor {

    boolean supports(String fileName, String contentType);

    ExtractedDocumentText extract(StoredDocumentFile file);
}
