package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentIngestion;
import com.example.agentbackend.rag.domain.DocumentIngestionStage;
import com.example.agentbackend.rag.domain.DocumentIngestionStatus;
import com.example.agentbackend.rag.domain.DocumentSourceType;
import com.example.agentbackend.rag.domain.DocumentStatus;
import com.example.agentbackend.rag.domain.KnowledgeBase;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;

import com.example.agentbackend.rag.domain.DocumentChunk;
import com.example.agentbackend.rag.store.DocumentIngestionStore;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "agent.model.embedding.provider=stub",
        "agent.rag.upload-dir=target/test-uploads"
})
class DocumentIngestionServiceTests {

    @Autowired
    private KnowledgeBaseService knowledgeBaseService;

    @Autowired
    private DocumentIngestionService ingestionService;

    @Autowired
    private DocumentIngestionStore ingestionStore;

    private DocumentIngestion awaitIngestionComplete(UUID ingestionId) throws Exception {
        DocumentIngestion ingestion;
        int maxWait = 60; // seconds
        for (int i = 0; i < maxWait; i++) {
            ingestion = ingestionStore.findById(ingestionId).orElse(null);
            if (ingestion != null && (ingestion.status() == DocumentIngestionStatus.READY
                    || ingestion.status() == DocumentIngestionStatus.FAILED)) {
                return ingestion;
            }
            Thread.sleep(1000);
        }
        ingestion = ingestionStore.findById(ingestionId).orElse(null);
        assertThat(ingestion).isNotNull();
        return ingestion;
    }

    @Test
    void uploadsTextDocumentChunksAndEmbedsIt() throws Exception {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-ingest-success",
                "Upload KB",
                "Uploaded documents",
                Map.of()
        );
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "tracking.txt",
                "text/plain",
                "Package tracking starts after USPS receives the package. Customers can check delivery updates.".getBytes()
        );

        DocumentIngestionResult result = ingestionService.uploadAndIngest(
                knowledgeBase.id(),
                "tenant-ingest-success",
                "Tracking FAQ",
                file,
                40,
                5,
                "fixed",
                true,
                Map.of("topic", "tracking")
        );

        // Async processing — initial result is UPLOADED
        assertThat(result.ingestion().status()).isEqualTo(DocumentIngestionStatus.UPLOADED);
        assertThat(result.ingestion().storagePath()).contains("tracking.txt");

        // Wait for async processing to complete
        DocumentIngestion completed = awaitIngestionComplete(result.ingestion().id());
        assertThat(completed.status()).isEqualTo(DocumentIngestionStatus.READY);
        assertThat(completed.currentStage()).isEqualTo(DocumentIngestionStage.COMPLETE);
        assertThat(completed.documentId()).isNotNull();
        assertThat(completed.chunkCount()).isPositive();
        assertThat(completed.embeddedChunkCount()).isEqualTo(completed.chunkCount());
        assertThat(ingestionService.listIngestions(knowledgeBase.id()))
                .extracting(ingestion -> ingestion.id())
                .contains(result.ingestion().id());
    }

    @Test
    void uploadsPdfDocumentToReady() throws Exception {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-ingest-pdf",
                "PDF KB",
                "PDF documents",
                Map.of()
        );
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "tracking.pdf",
                "application/pdf",
                pdfBytes("PDF package tracking scan policy")
        );

        DocumentIngestionResult result = ingestionService.uploadAndIngest(
                knowledgeBase.id(),
                "tenant-ingest-pdf",
                "PDF Tracking FAQ",
                file,
                60,
                5,
                "fixed",
                true,
                Map.of()
        );

        // Async — initial result is UPLOADED
        assertThat(result.ingestion().status()).isEqualTo(DocumentIngestionStatus.UPLOADED);

        // Wait for async processing
        DocumentIngestion completed = awaitIngestionComplete(result.ingestion().id());
        assertThat(completed.status()).isEqualTo(DocumentIngestionStatus.READY);
        assertThat(completed.sourceType()).isEqualTo(DocumentSourceType.PDF);
    }

    @Test
    void uploadsWordDocumentToReady() throws Exception {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-ingest-word",
                "Word KB",
                "Word documents",
                Map.of()
        );
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "returns.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                wordBytes("Word return policy support approval")
        );

        DocumentIngestionResult result = ingestionService.uploadAndIngest(
                knowledgeBase.id(),
                "tenant-ingest-word",
                "Word Return FAQ",
                file,
                60,
                5,
                "fixed",
                true,
                Map.of()
        );

        // Async — initial result is UPLOADED
        assertThat(result.ingestion().status()).isEqualTo(DocumentIngestionStatus.UPLOADED);

        // Wait for async processing
        DocumentIngestion completed = awaitIngestionComplete(result.ingestion().id());
        assertThat(completed.status()).isEqualTo(DocumentIngestionStatus.READY);
        assertThat(completed.sourceType()).isEqualTo(DocumentSourceType.WORD);
    }

    @Test
    void recordsUnsupportedFileAsUploadFailure() throws Exception {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-ingest-failure",
                "Failure KB",
                "Unsupported documents",
                Map.of()
        );
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "orders.csv",
                "text/csv",
                "order_id,status".getBytes()
        );

        DocumentIngestionResult result = ingestionService.uploadAndIngest(
                knowledgeBase.id(),
                "tenant-ingest-failure",
                "Orders Export",
                file,
                80,
                10,
                "fixed",
                true,
                Map.of()
        );

        // Async — initial result is UPLOADED, process fails during parse
        assertThat(result.ingestion().status()).isEqualTo(DocumentIngestionStatus.UPLOADED);

        // Wait for async processing to fail
        DocumentIngestion completed = awaitIngestionComplete(result.ingestion().id());
        assertThat(completed.status()).isEqualTo(DocumentIngestionStatus.FAILED);
        assertThat(completed.errorMessage()).contains("Unsupported file type");
    }

    @Test
    void reuploadTextDocumentReplacesChunks() throws Exception {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-reupload", "Reupload KB", "Testing reupload", Map.of());

        MockMultipartFile file1 = new MockMultipartFile(
                "file", "policy-v1.md", "text/markdown",
                "## Version 1\nOriginal policy content.".getBytes());
        DocumentIngestionResult first = ingestionService.uploadAndIngest(
                knowledgeBase.id(), "tenant-reupload", "Return Policy", file1,
                40, 5, "fixed", true, Map.of("version", "1"));

        // Wait for async first upload to complete
        DocumentIngestion firstCompleted = awaitIngestionComplete(first.ingestion().id());
        UUID docId = firstCompleted.documentId();

        MockMultipartFile file2 = new MockMultipartFile(
                "file", "policy-v2.md", "text/markdown",
                "## Version 2\nUpdated policy.\n\n## New Section\nExtended coverage.".getBytes());
        DocumentIngestionResult reuploaded = ingestionService.reuploadAndIngest(
                knowledgeBase.id(), docId, "tenant-reupload", file2,
                40, 5, "fixed", true, Map.of("version", "2"));

        // Async — initial result is UPLOADED
        assertThat(reuploaded.ingestion().status())
                .isEqualTo(DocumentIngestionStatus.UPLOADED);

        // Wait for async reupload to complete
        DocumentIngestion completed = awaitIngestionComplete(reuploaded.ingestion().id());
        assertThat(completed.status()).isEqualTo(DocumentIngestionStatus.READY);
        assertThat(completed.documentId()).isEqualTo(docId);

        // Verify old chunks are replaced by new ones
        List<DocumentChunk> allChunks = knowledgeBaseService.listChunks(docId);
        assertThat(allChunks).isNotEmpty();
        assertThat(allChunks)
                .extracting(DocumentChunk::content)
                .anyMatch(content -> content.contains("Updated policy"));
        assertThat(allChunks)
                .extracting(DocumentChunk::content)
                .noneMatch(content -> content.contains("Original policy content"));
    }

    private byte[] pdfBytes(String text) throws Exception {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(72, 720);
                stream.showText(text);
                stream.endText();
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private byte[] wordBytes(String text) throws Exception {
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.createParagraph().createRun().setText(text);
            document.write(output);
            return output.toByteArray();
        }
    }
}
