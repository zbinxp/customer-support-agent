package com.example.agentbackend.rag.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class DocumentChunker {

    public static final int DEFAULT_CHUNK_SIZE = 500;
    public static final int DEFAULT_OVERLAP = 80;

    public List<ChunkDraft> chunk(String content, int chunkSize, int overlap) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        if (chunkSize <= 0) {
            throw new IllegalArgumentException("chunkSize must be positive");
        }
        if (overlap < 0 || overlap >= chunkSize) {
            throw new IllegalArgumentException("overlap must be greater than or equal to 0 and smaller than chunkSize");
        }

        System.out.println("[chunker] content.length=" + content.length() + " chunkSize=" + chunkSize + " overlap=" + overlap);

        List<Section> sections = parseSections(content);
        List<ChunkDraft> chunks = new ArrayList<>();
        int safetyLimit = (content.length() / Math.max(1, chunkSize - overlap)) + sections.size() + 100;
        for (Section section : sections) {
            String normalized = normalizeWhitespace(section.content());
            int start = 0;
            int iterations = 0;
            while (start < normalized.length() && iterations < safetyLimit) {
                iterations++;
                int end = Math.min(normalized.length(), start + chunkSize);
                if (end < normalized.length()) {
                    int prevEnd = end;
                    end = moveEndToWordBoundary(normalized, start, end);
                    if (end <= start) {
                        System.out.println("[chunker] WARN moveEndToWordBoundary returned " + end + " <= start " + start + " for section '" + section.title() + "', falling back");
                        end = prevEnd;
                    }
                }
                String chunkText = normalized.substring(start, end).trim();
                if (!chunkText.isBlank()) {
                    chunks.add(new ChunkDraft(section.title(), chunkText, estimateTokens(chunkText)));
                }
                if (end >= normalized.length()) {
                    break;
                }
                int nextStart = Math.max(0, end - overlap);
                if (nextStart <= start && end > start) {
                    System.out.println("[chunker] WARN nextStart=" + nextStart + " <= start=" + start + " end=" + end + " len=" + normalized.length());
                    nextStart = end;
                }
                start = nextStart;
            }
        }
        return chunks;
    }

    private List<Section> parseSections(String content) {
        List<Section> sections = new ArrayList<>();
        String currentTitle = null;
        StringBuilder currentContent = new StringBuilder();
        for (String line : content.split("\\R")) {
            if (line.matches("^#{1,6}\\s+.+")) {
                addSection(sections, currentTitle, currentContent);
                currentTitle = line.replaceFirst("^#{1,6}\\s+", "").trim();
                currentContent = new StringBuilder();
            } else {
                currentContent.append(line).append('\n');
            }
        }
        addSection(sections, currentTitle, currentContent);
        if (sections.isEmpty()) {
            sections.add(new Section(null, content));
        }
        return sections;
    }

    private void addSection(List<Section> sections, String title, StringBuilder content) {
        String text = content.toString().trim();
        if (!text.isBlank()) {
            sections.add(new Section(title, text));
        }
    }

    private String normalizeWhitespace(String text) {
        return text.replaceAll("\\s+", " ").trim();
    }

    private int moveEndToWordBoundary(String text, int start, int end) {
        int cursor = end;
        while (cursor > start && !Character.isWhitespace(text.charAt(cursor - 1))) {
            cursor--;
        }
        return cursor == start ? end : cursor;
    }

    private int estimateTokens(String text) {
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }

    private record Section(String title, String content) {
    }

    public record ChunkDraft(
            String sectionTitle,
            String content,
            int tokenCount
    ) {
    }
}
