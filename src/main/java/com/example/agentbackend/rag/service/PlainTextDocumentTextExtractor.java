package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

@Component
public class PlainTextDocumentTextExtractor implements DocumentTextExtractor {

    @Override
    public boolean supports(String fileName, String contentType) {
        String lower = fileName == null ? "" : fileName.toLowerCase();
        return lower.endsWith(".txt")
                || lower.endsWith(".md")
                || "text/plain".equalsIgnoreCase(contentType)
                || "text/markdown".equalsIgnoreCase(contentType);
    }

    @Override
    public ExtractedDocumentText extract(StoredDocumentFile file) {
        try {
            String text = Files.readString(file.path(), StandardCharsets.UTF_8);
            String lower = file.originalFileName().toLowerCase();
            DocumentSourceType sourceType = lower.endsWith(".md") ? DocumentSourceType.MARKDOWN : DocumentSourceType.TEXT;
            return new ExtractedDocumentText(sourceType, text);
        } catch (java.io.IOException exception) {
            throw new IllegalArgumentException("Unable to read text document: " + exception.getMessage(), exception);
        }
    }
}
