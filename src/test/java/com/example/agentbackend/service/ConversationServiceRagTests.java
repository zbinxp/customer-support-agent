package com.example.agentbackend.service;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.service.KnowledgeBaseService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "agent.model.embedding.provider=stub",
        "agent.model.chat.provider=stub",
        "agent.store.conversation=in-memory"
})
class ConversationServiceRagTests {

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private KnowledgeBaseService knowledgeBaseService;

    @Test
    void sendsRagMessageWithCitations() {
        var conversation = conversationService.createConversation("tenant-rag-day12-a", "user-1", "RAG test", null);
        var knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-day12-a",
                "Day 12 KB",
                "RAG answer tests",
                Map.of()
        );
        var imported = knowledgeBaseService.importDocument(
                knowledgeBase.id(),
                "tenant-rag-day12-a",
                "Refund Policy",
                DocumentSourceType.TEXT,
                "docs/refund-day12.txt",
                "refund payment method",
                100,
                10,
                Map.of()
        );
        knowledgeBaseService.embedDocumentChunks(imported.document().id());

        var result = conversationService.sendRagMessage(
                conversation.id(),
                knowledgeBase.id(),
                "refund payment method",
                3,
                null
        );

        assertThat(result.citations()).hasSize(1);
        assertThat(result.citations().get(0).documentId()).isEqualTo(imported.document().id());
        assertThat(result.citations().get(0).chunkIndex()).isZero();
        assertThat(result.assistantMessage().content()).contains("引用:");
        assertThat(result.assistantMessage().metadata())
                .containsEntry("messageType", "rag")
                .containsEntry("knowledgeBaseId", knowledgeBase.id().toString());
        assertThat((List<?>) result.assistantMessage().metadata().get("citations")).hasSize(1);
        assertThat(result.assistantMessage().metadata())
                .containsEntry("originalQuery", "refund payment method");
        assertThat((String) result.assistantMessage().metadata().get("rewrittenQuery")).contains("return");
        assertThat(result.agentRun().context())
                .containsEntry("originalQuery", "refund payment method");
        assertThat((String) result.agentRun().context().get("rewrittenQuery")).contains("return");
        Map<?, ?> retrievalTrace = (Map<?, ?>) result.agentRun().context().get("retrievalTrace");
        assertThat(retrievalTrace.containsKey("recallBeforeRerank")).isTrue();
        assertThat(retrievalTrace.containsKey("reranked")).isTrue();
        assertThat(retrievalTrace.get("rewriteStrategy")).isEqualTo("model_with_rule_fallback");
        assertThat(retrievalTrace.get("modelRewriteAttempted")).isEqualTo(true);
        assertThat(result.agentRun().finalAnswer()).isEqualTo(result.assistantMessage().content());
        assertThat(result.agentRun().usage().model()).isEqualTo("stub-chat-v1");
    }

    @Test
    void sendsGroundedFallbackWhenNoChunksAreRetrieved() {
        var conversation = conversationService.createConversation("tenant-rag-day12-b", "user-1", "RAG fallback", null);
        var knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-rag-day12-b",
                "Empty KB",
                "No embedded chunks",
                Map.of()
        );

        var result = conversationService.sendRagMessage(
                conversation.id(),
                knowledgeBase.id(),
                "What is the refund policy?",
                3,
                null
        );

        assertThat(result.citations()).isEmpty();
        assertThat(result.assistantMessage().content()).isEqualTo("无法从知识库确认该问题。");
        assertThat((String) result.agentRun().context().get("rewrittenQuery")).contains("return");
        assertThat(result.agentRun().usage().provider()).isEqualTo("rag");
        assertThat(result.agentRun().usage().model()).isEqualTo("no-model");
    }
}
