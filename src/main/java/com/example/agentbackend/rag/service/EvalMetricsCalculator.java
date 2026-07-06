package com.example.agentbackend.rag.service;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class EvalMetricsCalculator {

    public EvalMetrics compute(List<RetrievedChunk> retrievedChunks,
                                UUID expectedDocId, Integer expectedChunkIdx) {
        if (retrievedChunks == null || retrievedChunks.isEmpty()) {
            return new EvalMetrics(false, false, 0, 0, 0);
        }

        int topK = retrievedChunks.size();
        int firstHitRank = -1;
        int hitCount = 0;
        double dcg = 0;
        double idcg = 0;

        for (int i = 0; i < retrievedChunks.size(); i++) {
            RetrievedChunk chunk = retrievedChunks.get(i);
            boolean isHit = isHit(chunk, expectedDocId, expectedChunkIdx);

            if (isHit) {
                hitCount++;
                if (firstHitRank < 0) {
                    firstHitRank = i + 1; // 1-based rank
                }
            }

            // DCG: relevance / log2(rank+1), binary relevance (1 = hit)
            double relevance = isHit ? 1 : 0;
            dcg += relevance / log2(i + 2);
        }

        // IDCG: ideal DCG (all relevant at top positions)
        for (int i = 0; i < Math.min(hitCount, topK); i++) {
            idcg += 1.0 / log2(i + 2);
        }

        double mrr = firstHitRank > 0 ? 1.0 / firstHitRank : 0;
        double ndcg = idcg > 0 ? dcg / idcg : 0;
        double recallAtK = hitCount > 0 ? 1.0 : 0; // binary: single relevant item per case

        boolean top1Hit = !retrievedChunks.isEmpty() && isHit(retrievedChunks.get(0), expectedDocId, expectedChunkIdx);
        boolean topKHit = firstHitRank > 0;

        return new EvalMetrics(top1Hit, topKHit, mrr, ndcg, recallAtK);
    }

    private boolean isHit(RetrievedChunk chunk, UUID expectedDocId, Integer expectedChunkIdx) {
        if (expectedDocId == null) return false;
        boolean docMatches = expectedDocId.equals(chunk.documentId());
        if (!docMatches) return false;
        if (expectedChunkIdx != null) {
            return expectedChunkIdx == chunk.chunkIndex();
        }
        return true;
    }

    private double log2(int x) {
        return Math.log(x) / Math.log(2);
    }

    public record EvalMetrics(
            boolean top1Hit,
            boolean topKHit,
            double mrr,
            double ndcg,
            double recallAtK
    ) {}

    public record RetrievedChunk(
            UUID chunkId,
            int chunkIndex,
            UUID documentId,
            double score,
            double retrievalScore,
            double rerankScore
    ) {}
}
