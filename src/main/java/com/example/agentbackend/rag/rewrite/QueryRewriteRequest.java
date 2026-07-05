package com.example.agentbackend.rag.rewrite;

import java.util.List;
import java.util.UUID;

public record QueryRewriteRequest(
        UUID conversationId,
        UUID knowledgeBaseId,
        String tenantId,
        String originalQuery,
        List<String> recentMessages
) {
}
