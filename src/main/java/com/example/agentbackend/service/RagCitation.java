package com.example.agentbackend.service;

import java.util.UUID;

public record RagCitation(
        UUID documentId,
        int chunkIndex,
        String sectionTitle,
        double score,
        String contentPreview
) {
}
