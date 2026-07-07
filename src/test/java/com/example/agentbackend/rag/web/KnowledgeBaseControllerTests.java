package com.example.agentbackend.rag.web;

import com.example.agentbackend.rag.domain.KnowledgeBase;
import com.example.agentbackend.rag.service.KnowledgeBaseService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "agent.model.embedding.provider=stub",
        "agent.rag.upload-dir=target/test-controller-uploads"
})
@AutoConfigureMockMvc
class KnowledgeBaseControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private KnowledgeBaseService knowledgeBaseService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void uploadsDocumentSearchesWithTraceAndEvaluates() throws Exception {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-kb-controller",
                "Controller KB",
                "Controller smoke tests",
                Map.of()
        );
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "tracking.md",
                "text/markdown",
                """
                        # Tracking
                        USPS tracking updates after the carrier receives and scans a package.
                        Customers should verify the tracking number before opening a missing mail ticket.
                        """.getBytes()
        );

        String uploadBody = mockMvc.perform(multipart("/api/knowledge-bases/{knowledgeBaseId}/documents/uploads", knowledgeBase.id())
                        .file(file)
                        .param("tenantId", "tenant-kb-controller")
                        .param("title", "Tracking FAQ")
                        .param("chunkSize", "60")
                        .param("overlap", "5")
                        .param("metadataJson", "{\"source\":\"controller-test\"}")
                        .param("autoEmbed", "true"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ingestion.status").value("UPLOADED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode upload = objectMapper.readTree(uploadBody);
        String ingestionId = upload.at("/ingestion/id").asText();

        // Poll until async processing completes
        String documentId;
        int maxWait = 30;
        for (int i = 0; i <= maxWait; i++) {
            String ingestBody = mockMvc.perform(get("/api/knowledge-bases/{knowledgeBaseId}/ingestions", knowledgeBase.id()))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            JsonNode ingestions = objectMapper.readTree(ingestBody);
            JsonNode ingestion = ingestions.get(0);
            String status = ingestion != null ? ingestion.at("/status").asText() : "";
            if ("READY".equals(status)) {
                documentId = ingestion.at("/documentId").asText();
                assertThat(documentId).isNotBlank();
                break;
            }
            if ("FAILED".equals(status)) {
                throw new AssertionError("Ingestion failed: " + ingestion.at("/errorMessage").asText());
            }
            Thread.sleep(1000);
        }
        // Fetch the now-ready ingestion to get documentId
        String ingestBody = mockMvc.perform(get("/api/knowledge-bases/{knowledgeBaseId}/ingestions", knowledgeBase.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("READY"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        documentId = objectMapper.readTree(ingestBody).at("/0/documentId").asText();

        mockMvc.perform(get("/api/knowledge-bases/{knowledgeBaseId}/search-with-trace", knowledgeBase.id())
                        .param("tenantId", "tenant-kb-controller")
                        .param("query", "tracking number carrier scan")
                        .param("topK", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].chunk.documentId").value(documentId))
                .andExpect(jsonPath("$.trace.originalQuery").value("tracking number carrier scan"))
                .andExpect(jsonPath("$.trace.reranked").isArray());

        Map<String, Object> evalRequest = Map.of(
                "tenantId", "tenant-kb-controller",
                "topK", 3,
                "cases", List.of(Map.of(
                        "question", "tracking number carrier scan",
                        "expectedDocumentId", documentId,
                        "expectedChunkIndex", 0
                ))
        );

        String evalBody = mockMvc.perform(post("/api/knowledge-bases/{knowledgeBaseId}/eval", knowledgeBase.id())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(evalRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCases").value(1))
                .andExpect(jsonPath("$.topKHits").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(objectMapper.readTree(evalBody).at("/results/0/trace/rewrittenQuery").asText()).isNotBlank();
    }
}
