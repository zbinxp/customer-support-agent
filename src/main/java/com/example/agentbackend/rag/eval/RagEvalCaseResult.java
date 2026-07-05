package com.example.agentbackend.rag.eval;

import com.example.agentbackend.rag.service.KnowledgeSearchResult;
import com.example.agentbackend.rag.service.KnowledgeSearchTrace;

import java.util.List;
import java.util.UUID;

public record RagEvalCaseResult(
        String question,
        UUID expectedDocumentId,
        Integer expectedChunkIndex,
        boolean top1Hit,
        boolean topKHit,
        List<KnowledgeSearchResult> retrieved,
        KnowledgeSearchTrace trace
) {
}
