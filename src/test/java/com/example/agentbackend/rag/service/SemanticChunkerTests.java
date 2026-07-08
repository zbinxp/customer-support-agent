package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.model.EmbeddingModelClient;
import com.example.agentbackend.rag.model.EmbeddingRequest;
import com.example.agentbackend.rag.model.EmbeddingResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SemanticChunkerTests {

    private final SemanticChunkerConfig config = new SemanticChunkerConfig();

    {
        config.setMinChunkSize(50);
        config.setMaxChunkSize(200);
        config.setSimilarityThreshold(0.7);
        config.setSectionMaxChars(500);
    }

    private FakeEmbeddingModelClient fakeClient(List<List<Double>> perSegmentVectors) {
        return new FakeEmbeddingModelClient(perSegmentVectors);
    }

    private SemanticChunker chunkerWithFake(List<List<Double>> perSegmentVectors) {
        return new SemanticChunker(config, fakeClient(perSegmentVectors));
    }

    /** Create a normalized 4-d vector with a specific direction, 0 = +x axis, π/2 = +y. */
    private List<Double> vec(double angleRad) {
        double[] raw = {Math.cos(angleRad), Math.sin(angleRad), 0, 0};
        double norm = Math.sqrt(raw[0]*raw[0] + raw[1]*raw[1] + raw[2]*raw[2] + raw[3]*raw[3]);
        return List.of(raw[0]/norm, raw[1]/norm, raw[2]/norm, raw[3]/norm);
    }

    @Test
    void singleChunkWhenHighCoherence() {
        var chunker = chunkerWithFake(List.of(vec(0.0), vec(0.1), vec(0.2)));
        String section = "Paragraph one content here.\n\nParagraph two similar topic.\n\nParagraph three same topic.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(1);
    }

    @Test
    void splitsAtTopicBoundary() {
        config.setMinChunkSize(1);
        // 4 segments with sims: cos(0.2)=0.98, cos(1.3)=0.26, cos(0.3)=0.96 → split between seg 2 and 3
        var chunker = chunkerWithFake(List.of(vec(0.0), vec(0.2), vec(1.5), vec(1.8)));
        String section = "Introduction to installation.\n\nPrerequisites and requirements.\n\nAdvanced configuration.\n\nTroubleshooting common errors.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(2);
    }

    @Test
    void respectsMaxChunkSize() {
        config.setMinChunkSize(1);
        config.setMaxChunkSize(18);
        var chunker = chunkerWithFake(List.of(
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
            assertThat(draft.tokenCount()).isLessThanOrEqualTo(18);
        }
    }

    @Test
    void respectsMinChunkSize() {
        var chunker = chunkerWithFake(List.of(vec(0.0), vec(2.5)));  // very different, but both short → merge
        String section = "Short.\n\nAlso short.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(1);
    }

    @Test
    void codeBlockPreservedAtomic() {
        config.setMaxChunkSize(500);
        var chunker = chunkerWithFake(List.of(vec(0.0)));
        String section = "Some intro text.\n\n```\ncode line 1\ncode line 2\ncode line 3\n```\n\nConclusion.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).isNotEmpty();
        boolean containsCodeBlock = drafts.stream()
                .anyMatch(d -> d.content().contains("code line 1") && d.content().contains("code line 3"));
        assertThat(containsCodeBlock).isTrue();
    }

    @Test
    void tablePreserved() {
        var chunker = chunkerWithFake(List.of(vec(0.0)));
        String section = "| H1 | H2 |\n|----|----|\n| A  | B  |\n| C  | D  |\n\nSome text after.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).isNotEmpty();
    }

    @Test
    void lastChunkBelowMinSizeMergedIntoPrevious() {
        config.setMinChunkSize(50);
        config.setMaxChunkSize(200);
        // First segment is large enough to stand alone, second is tiny
        var chunker = chunkerWithFake(List.of(vec(0.0), vec(2.0)));
        String section = "This is a paragraph that is long enough to be well above the minimum token size by itself. "
                + "It contains enough text to ensure it is not too small. The paragraph keeps going with more "
                + "details about installation, account setup, billing policy, support escalation, customer "
                + "notifications, service windows, regional availability, audit logging, and operational handoffs. "
                + "These extra clauses make the estimated token count comfortably larger than the minimum.\n\nShort.";
        var drafts = chunker.chunkSection("Test", section);
        assertThat(drafts).hasSize(1);
        assertThat(drafts.get(0).content()).contains("Short.");
    }

    @Test
    void emptySectionReturnsEmpty() {
        var chunker = chunkerWithFake(List.of());
        var drafts = chunker.chunkSection("Empty", "");
        assertThat(drafts).isEmpty();
    }

    @Test
    void fastPathForThreeOrFewerSegments() {
        var client = fakeClient(List.of());
        var chunker = new SemanticChunker(config, client);
        String section = "Para one.\n\nPara two.\n\nPara three.";
        chunker.chunkSection("Test Section", section);
        assertThat(client.embedBatchCalls).isZero();
    }

    @Test
    void sentenceLevelFallbackForLongParagraph() {
        config.setMaxChunkSize(30);
        var chunker = chunkerWithFake(List.of());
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
        var chunker = chunkerWithFake(List.of(vec(0.0), vec(2.5)));  // dissimilar but short → merge
        String section = "Short first paragraph.\n\nVery short second para.";
        var drafts = chunker.chunkSection("Test Section", section);
        assertThat(drafts).hasSize(1);
    }

    @Test
    void chunkHandlesEntireDocument() {
        var chunker = chunkerWithFake(List.of(vec(0.0), vec(0.1), vec(1.5), vec(0.2)));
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

    @Test
    void mergesTinyChunksAcrossMarkdownSectionsWhenTheyFitTokenBudget() {
        config.setMinChunkSize(10);
        config.setMaxChunkSize(80);
        var chunker = chunkerWithFake(List.of());
        String content = """
                # Status
                OK

                # Details
                Refund requests are reviewed by support before being forwarded to billing.
                """;

        var drafts = chunker.chunk(content);

        assertThat(drafts).hasSize(1);
        assertThat(drafts.get(0).content()).contains("OK");
        assertThat(drafts.get(0).content()).contains("Refund requests");
        assertThat(drafts.get(0).tokenCount()).isLessThanOrEqualTo(80);
    }

    @Test
    void usesTokenCountsForMinimumMergeDecision() {
        config.setMinChunkSize(10);
        config.setMaxChunkSize(40);
        var chunker = chunkerWithFake(List.of(vec(0.0), vec(2.5), vec(2.6), vec(2.7)));
        String section = "Short.\n\nAlso short.\n\nStill short.\n\nFinal short.";

        var drafts = chunker.chunkSection("Test Section", section);

        assertThat(drafts).hasSize(1);
        assertThat(drafts.get(0).tokenCount()).isGreaterThanOrEqualTo(10);
    }

    private static class FakeEmbeddingModelClient implements EmbeddingModelClient {
        private final List<List<Double>> perSegmentVectors;
        private int embedBatchCalls;

        private FakeEmbeddingModelClient(List<List<Double>> perSegmentVectors) {
            this.perSegmentVectors = perSegmentVectors;
        }

        @Override
        public EmbeddingResponse embed(EmbeddingRequest request) {
            throw new UnsupportedOperationException("Use embedBatch in SemanticChunker tests");
        }

        @Override
        public List<EmbeddingResponse> embedBatch(List<String> inputs) {
            embedBatchCalls++;
            List<EmbeddingResponse> responses = new java.util.ArrayList<>();
            for (int i = 0; i < inputs.size() && i < perSegmentVectors.size(); i++) {
                responses.add(new EmbeddingResponse("test", "test-model", perSegmentVectors.get(i), 4, 1));
            }
            return responses;
        }
    }
}
