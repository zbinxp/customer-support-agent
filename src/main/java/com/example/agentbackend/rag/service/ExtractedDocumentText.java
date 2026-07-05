package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentSourceType;

public record ExtractedDocumentText(
        DocumentSourceType sourceType,
        String text
) {
}
