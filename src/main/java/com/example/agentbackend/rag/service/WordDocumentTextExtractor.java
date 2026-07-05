package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Component;

import java.nio.file.Files;

@Component
public class WordDocumentTextExtractor implements DocumentTextExtractor {

    @Override
    public boolean supports(String fileName, String contentType) {
        String lower = fileName == null ? "" : fileName.toLowerCase();
        return lower.endsWith(".docx")
                || "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equalsIgnoreCase(contentType);
    }

    @Override
    public ExtractedDocumentText extract(StoredDocumentFile file) {
        try (java.io.InputStream input = Files.newInputStream(file.path());
             XWPFDocument document = new XWPFDocument(input)) {
            StringBuilder builder = new StringBuilder();
            for (XWPFParagraph paragraph : document.getParagraphs()) {
                String text = paragraph.getText();
                if (text != null && !text.isBlank()) {
                    builder.append(text).append(System.lineSeparator()).append(System.lineSeparator());
                }
            }
            return new ExtractedDocumentText(DocumentSourceType.WORD, builder.toString());
        } catch (java.io.IOException exception) {
            throw new IllegalArgumentException("Unable to extract Word document text: " + exception.getMessage(), exception);
        }
    }
}
