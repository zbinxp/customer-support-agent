package com.example.agentbackend.rag.service;

import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
public class DocumentTextExtractionService {

    private final List<DocumentTextExtractor> extractors;

    public DocumentTextExtractionService(List<DocumentTextExtractor> extractors) {
        this.extractors = extractors.stream()
                .sorted(Comparator.comparing(extractor -> extractor.getClass().getSimpleName()))
                .toList();
    }

    public ExtractedDocumentText extract(StoredDocumentFile file) {
        return extractors.stream()
                .filter(extractor -> extractor.supports(file.originalFileName(), file.contentType()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported file type. Supported: pdf, docx, md, txt."
                ))
                .extract(file);
    }

    public boolean supports(StoredDocumentFile file) {
        return extractors.stream()
                .anyMatch(extractor -> extractor.supports(file.originalFileName(), file.contentType()));
    }
}
