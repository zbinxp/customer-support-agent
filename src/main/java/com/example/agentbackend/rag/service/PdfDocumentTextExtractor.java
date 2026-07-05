package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.DocumentSourceType;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

@Component
public class PdfDocumentTextExtractor implements DocumentTextExtractor {

    @Override
    public boolean supports(String fileName, String contentType) {
        String lower = fileName == null ? "" : fileName.toLowerCase();
        return lower.endsWith(".pdf") || "application/pdf".equalsIgnoreCase(contentType);
    }

    @Override
    public ExtractedDocumentText extract(StoredDocumentFile file) {
        try (org.apache.pdfbox.pdmodel.PDDocument document = Loader.loadPDF(file.path().toFile())) {
            String text = new PDFTextStripper().getText(document);
            return new ExtractedDocumentText(DocumentSourceType.PDF, text);
        } catch (java.io.IOException exception) {
            throw new IllegalArgumentException("Unable to extract PDF text: " + exception.getMessage(), exception);
        }
    }
}
