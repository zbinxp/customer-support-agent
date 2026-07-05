package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentTextExtractionServiceTests {

    @TempDir
    Path tempDir;

    private final DocumentTextExtractionService extractionService = new DocumentTextExtractionService(List.of(
            new PdfDocumentTextExtractor(),
            new PlainTextDocumentTextExtractor(),
            new WordDocumentTextExtractor()
    ));

    @Test
    void extractsPlainTextAndMarkdownFiles() throws Exception {
        StoredDocumentFile textFile = storedFile("policy.txt", "text/plain", "Plain policy text");
        StoredDocumentFile markdownFile = storedFile("faq.md", "text/markdown", "# FAQ\nMarkdown answer");

        ExtractedDocumentText text = extractionService.extract(textFile);
        ExtractedDocumentText markdown = extractionService.extract(markdownFile);

        assertThat(text.sourceType()).isEqualTo(DocumentSourceType.TEXT);
        assertThat(text.text()).contains("Plain policy text");
        assertThat(markdown.sourceType()).isEqualTo(DocumentSourceType.MARKDOWN);
        assertThat(markdown.text()).contains("Markdown answer");
    }

    @Test
    void extractsPdfText() throws Exception {
        Path pdfPath = tempDir.resolve("shipping.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(72, 720);
                stream.showText("PDF package tracking policy");
                stream.endText();
            }
            document.save(pdfPath.toFile());
        }

        ExtractedDocumentText extracted = extractionService.extract(storedFile(pdfPath, "application/pdf"));

        assertThat(extracted.sourceType()).isEqualTo(DocumentSourceType.PDF);
        assertThat(extracted.text()).contains("PDF package tracking policy");
    }

    @Test
    void extractsWordText() throws Exception {
        Path wordPath = tempDir.resolve("returns.docx");
        try (XWPFDocument document = new XWPFDocument()) {
            XWPFParagraph paragraph = document.createParagraph();
            paragraph.createRun().setText("Word return policy");
            try (java.io.OutputStream output = Files.newOutputStream(wordPath)) {
                document.write(output);
            }
        }

        ExtractedDocumentText extracted = extractionService.extract(storedFile(
                wordPath,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        ));

        assertThat(extracted.sourceType()).isEqualTo(DocumentSourceType.WORD);
        assertThat(extracted.text()).contains("Word return policy");
    }

    @Test
    void rejectsUnsupportedFiles() throws Exception {
        StoredDocumentFile csvFile = storedFile("orders.csv", "text/csv", "order_id,status");

        assertThat(extractionService.supports(csvFile)).isFalse();
        assertThatThrownBy(() -> extractionService.extract(csvFile))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported file type");
    }

    private StoredDocumentFile storedFile(String fileName, String contentType, String content) throws Exception {
        Path path = tempDir.resolve(fileName);
        Files.writeString(path, content);
        return storedFile(path, contentType);
    }

    private StoredDocumentFile storedFile(Path path, String contentType) throws Exception {
        return new StoredDocumentFile(
                path.getFileName().toString(),
                contentType,
                Files.size(path),
                "sha256",
                path,
                "local-upload://test/" + path.getFileName()
        );
    }
}
