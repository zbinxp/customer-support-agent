package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.model.EmbeddingModelClient;
import com.example.agentbackend.rag.model.EmbeddingRequest;
import com.example.agentbackend.rag.model.EmbeddingResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SemanticChunkerTests {

    private final SemanticChunkerConfig config = new SemanticChunkerConfig();

    {
        config.setMinChunkSize(50);
        config.setMaxChunkSize(200);
        config.setSimilarityThreshold(0.7);
        config.setSectionMaxChars(500);
    }

    private EmbeddingModelClient mockClient(List<List<Double>> perSegmentVectors) {
        var client = mock(EmbeddingModelClient.class);
        when(client.embedBatch(any()))
                .thenAnswer(invocation -> {
                    List<String> inputs = invocation.getArgument(0);
                    List<EmbeddingResponse> responses = new java.util.ArrayList<>();
                    for (int i = 0; i < inputs.size() && i < perSegmentVectors.size(); i++) {
                        responses.add(new EmbeddingResponse("test", "test-model", perSegmentVectors.get(i), 4, 1));
                    }
                    return responses;
                });
        return client;
    }

    private SemanticChunker chunkerWithMock(List<List<Double>> perSegmentVectors) {
        return new SemanticChunker(config, mockClient(perSegmentVectors));
    }

    /** Create a normalized 4-d vector with a specific direction, 0 = +x axis, π/2 = +y. */
    private List<Double> vec(double angleRad) {
        double[] raw = {Math.cos(angleRad), Math.sin(angleRad), 0, 0};
        double norm = Math.sqrt(raw[0]*raw[0] + raw[1]*raw[1] + raw[2]*raw[2] + raw[3]*raw[3]);
        return List.of(raw[0]/norm, raw[1]/norm, raw[2]/norm, raw[3]/norm);
    }

    @Test
    void singleChunkWhenHighCoherence() {
        var chunker = chunkerWithMock(List.of(vec(0.0), vec(0.1), vec(0.2)));
        String section = "Paragraph one content here.\n\nParagraph two similar topic.\n\nParagraph three same topic.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(1);
    }

    @Test
    void splitsAtTopicBoundary() {
        // 4 segments with sims: cos(0.2)=0.98, cos(1.3)=0.26, cos(0.3)=0.96 → split between seg 2 and 3
        var chunker = chunkerWithMock(List.of(vec(0.0), vec(0.2), vec(1.5), vec(1.8)));
        String section = "Introduction to installation.\n\nPrerequisites and requirements.\n\nAdvanced configuration.\n\nTroubleshooting common errors.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(2);
    }

    @Test
    void respectsMaxChunkSize() {
        config.setMaxChunkSize(80);
        var chunker = chunkerWithMock(List.of(
                vec(0.0), vec(0.05), vec(0.1), vec(0.15), vec(0.2)
        ));
        String section = "AAAA AAAA AAAA AAAA AAAA AAAA AAAA AAAA AAAA AAAA\n\n" +
                "BBBB BBBB BBBB BBBB BBBB BBBB BBBB BBBB BBBB BBBB\n\n" +
                "CCCC CCCC CCCC CCCC CCCC CCCC CCCC CCCC CCCC CCCC\n\n" +
                "DDDD DDDD DDDD DDDD DDDD DDDD DDDD DDDD DDDD DDDD\n\n" +
                "EEEE EEEE EEEE EEEE EEEE EEEE EEEE EEEE EEEE EEEE";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSizeGreaterThanOrEqualTo(2);
        for (var draft : drafts) {
            assertThat(draft.content().length()).isLessThanOrEqualTo(80);
        }
    }

    @Test
    void respectsMinChunkSize() {
        var chunker = chunkerWithMock(List.of(vec(0.0), vec(2.5)));  // very different, but both short → merge
        String section = "Short.\n\nAlso short.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(1);
    }

    @Test
    void codeBlockPreservedAtomic() {
        config.setMaxChunkSize(500);
        var chunker = chunkerWithMock(List.of(vec(0.0)));
        String section = "Some intro text.\n\n```\ncode line 1\ncode line 2\ncode line 3\n```\n\nConclusion.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).isNotEmpty();
        boolean containsCodeBlock = drafts.stream()
                .anyMatch(d -> d.content().contains("code line 1") && d.content().contains("code line 3"));
        assertThat(containsCodeBlock).isTrue();
    }

    @Test
    void tablePreserved() {
        var chunker = chunkerWithMock(List.of(vec(0.0)));
        String section = "| H1 | H2 |\n|----|----|\n| A  | B  |\n| C  | D  |\n\nSome text after.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).isNotEmpty();
    }

    @Test
    void lastChunkBelowMinSizeMergedIntoPrevious() {
        config.setMinChunkSize(50);
        config.setMaxChunkSize(200);
        // First segment is large enough to stand alone, second is tiny
        var chunker = chunkerWithMock(List.of(vec(0.0), vec(2.0)));
        String section = "This is a paragraph that is long enough to be well above the min chunk size by itself. "
                + "It contains enough text to ensure it's not too small.\n\nShort.";
        var drafts = chunker.chunkSection("Test", section);
        assertThat(drafts).hasSize(1);
        assertThat(drafts.get(0).content()).contains("Short.");
    }

    @Test
    void emptySectionReturnsEmpty() {
        var chunker = chunkerWithMock(List.of());
        var drafts = chunker.chunkSection("Empty", "");
        assertThat(drafts).isEmpty();
    }

    @Test
    void fastPathForThreeOrFewerSegments() {
        var client = mock(EmbeddingModelClient.class);
        var chunker = new SemanticChunker(config, client);
        String section = "Para one.\n\nPara two.\n\nPara three.";
        chunker.chunkSection("Test Section", section);
        verify(client, never()).embedBatch(any());
    }

    @Test
    void sentenceLevelFallbackForLongParagraph() {
        config.setMaxChunkSize(100);
        var chunker = chunkerWithMock(List.of());
        String section = "This is the first sentence of a very long paragraph that goes on and on about the topic. "
                + "This is the second sentence which continues discussing the same subject matter. "
                + "This is the third sentence which is also quite long and verbose in its description.";
        var drafts = chunker.chunkSection("Test", section);
        assertThat(drafts).isNotEmpty();
    }

    @Test
    void ruleConflictMinChunkTakesPriority() {
        config.setMinChunkSize(100);
        config.setMaxChunkSize(500);
        var chunker = chunkerWithMock(List.of(vec(0.0), vec(2.5)));  // dissimilar but short → merge
        String section = "Short first paragraph.\n\nVery short second para.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(1);
    }

    @Test
    void chunkHandlesEntireDocument() {
        var chunker = chunkerWithMock(List.of(vec(0.0), vec(0.1), vec(1.5), vec(0.2)));
        String content = """
                # Installation
                First step of installation.

                Second step of installation.

                # Configuration
                Configure the system.
                """;
        var drafts = chunker.chunk(content);
        assertThat(drafts).isNotEmpty();
        assertThat(drafts).allMatch(d -> d.sectionTitle() != null);
    }
}
