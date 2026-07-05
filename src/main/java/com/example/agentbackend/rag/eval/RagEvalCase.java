package com.example.agentbackend.rag.eval;

import java.util.UUID;

public record RagEvalCase(
        String question,
        UUID expectedDocumentId,
        Integer expectedChunkIndex
) {
}
