package com.example.agentbackend.rag.service;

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

    @Test
    void uploadsTextDocumentChunksAndEmbedsIt() {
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

        assertThat(result.ingestion().status()).isEqualTo(DocumentIngestionStatus.READY);
        assertThat(result.ingestion().currentStage()).isEqualTo(DocumentIngestionStage.COMPLETE);
        assertThat(result.ingestion().documentId()).isEqualTo(result.document().id());
        assertThat(result.ingestion().chunkCount()).isEqualTo(result.chunks().size());
        assertThat(result.ingestion().embeddedChunkCount()).isEqualTo(result.chunks().size());
        assertThat(result.document().status()).isEqualTo(DocumentStatus.EMBEDDED);
        assertThat(result.document().metadata())
                .containsEntry("topic", "tracking")
                .containsKey("summary")
                .containsKey("sha256");
        assertThat(result.ingestion().storagePath()).contains("tracking.txt");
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

        assertThat(result.ingestion().status()).isEqualTo(DocumentIngestionStatus.READY);
        assertThat(result.ingestion().sourceType()).isEqualTo(DocumentSourceType.PDF);
        assertThat(result.document().status()).isEqualTo(DocumentStatus.EMBEDDED);
        assertThat(result.chunks()).isNotEmpty();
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

        assertThat(result.ingestion().status()).isEqualTo(DocumentIngestionStatus.READY);
        assertThat(result.ingestion().sourceType()).isEqualTo(DocumentSourceType.WORD);
        assertThat(result.document().status()).isEqualTo(DocumentStatus.EMBEDDED);
        assertThat(result.chunks()).isNotEmpty();
    }

    @Test
    void recordsUnsupportedFileAsUploadFailure() {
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

        assertThat(result.ingestion().status()).isEqualTo(DocumentIngestionStatus.FAILED);
        assertThat(result.ingestion().currentStage()).isEqualTo(DocumentIngestionStage.UPLOAD);
        assertThat(result.ingestion().errorStage()).isEqualTo(DocumentIngestionStage.UPLOAD);
        assertThat(result.ingestion().errorMessage()).contains("Unsupported file type");
        assertThat(result.document()).isNull();
        assertThat(result.chunks()).isEmpty();
        assertThat(ingestionService.getIngestion(result.ingestion().id()).status())
                .isEqualTo(DocumentIngestionStatus.FAILED);
    }

    @Test
    void reuploadTextDocumentReplacesChunks() {
        KnowledgeBase knowledgeBase = knowledgeBaseService.createKnowledgeBase(
                "tenant-reupload", "Reupload KB", "Testing reupload", Map.of());

        MockMultipartFile file1 = new MockMultipartFile(
                "file", "policy-v1.md", "text/markdown",
                "## Version 1\nOriginal policy content.".getBytes());
        DocumentIngestionResult first = ingestionService.uploadAndIngest(
                knowledgeBase.id(), "tenant-reupload", "Return Policy", file1,
                40, 5, "fixed", true, Map.of("version", "1"));

        UUID docId = first.document().id();
        assertThat(first.chunks()).isNotEmpty();

        MockMultipartFile file2 = new MockMultipartFile(
                "file", "policy-v2.md", "text/markdown",
                "## Version 2\nUpdated policy.\n\n## New Section\nExtended coverage.".getBytes());
        DocumentIngestionResult reuploaded = ingestionService.reuploadAndIngest(
                knowledgeBase.id(), docId, "tenant-reupload", file2,
                40, 5, "fixed", true, Map.of("version", "2"));

        assertThat(reuploaded.ingestion().status())
                .isEqualTo(DocumentIngestionStatus.READY);
        assertThat(reuploaded.ingestion().documentId()).isEqualTo(docId);
        assertThat(reuploaded.document().id()).isEqualTo(docId);
        assertThat(reuploaded.chunks()).isNotEmpty();

        // Verify old chunks are replaced by new ones
        List<DocumentChunk> allChunks = knowledgeBaseService.listChunks(docId);
        assertThat(allChunks).hasSize(reuploaded.chunks().size());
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
