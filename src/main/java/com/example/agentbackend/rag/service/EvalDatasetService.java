package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.domain.EvalCase;
import com.example.agentbackend.rag.domain.EvalDataset;
import com.example.agentbackend.rag.store.EvalCaseStore;
import com.example.agentbackend.rag.store.EvalDatasetStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class EvalDatasetService {

    private final EvalDatasetStore datasetStore;
    private final EvalCaseStore caseStore;

    public EvalDatasetService(EvalDatasetStore datasetStore, EvalCaseStore caseStore) {
        this.datasetStore = datasetStore;
        this.caseStore = caseStore;
    }

    public EvalDataset createDataset(String name, String description, String tenantId) {
        Instant now = Instant.now();
        return datasetStore.save(new EvalDataset(
                UUID.randomUUID(), name, description, tenantId, now, now
        ));
    }

    public EvalDataset updateDataset(UUID id, String name, String description) {
        EvalDataset existing = datasetStore.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Dataset not found: " + id));
        return datasetStore.save(new EvalDataset(
                id, name, description, existing.tenantId(),
                existing.createdAt(), Instant.now()
        ));
    }

    public EvalDataset getDataset(UUID id) {
        return datasetStore.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Dataset not found: " + id));
    }

    public List<EvalDataset> listDatasets(String tenantId) {
        return datasetStore.findByTenantId(tenantId);
    }

    public void deleteDataset(UUID id) {
        datasetStore.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Dataset not found: " + id));
        datasetStore.deleteById(id);
    }

    public EvalCase createCase(UUID datasetId, String question, UUID expectedDocumentId,
                                Integer expectedChunkIndex, String goldenAnswer) {
        datasetStore.findById(datasetId)
                .orElseThrow(() -> new IllegalArgumentException("Dataset not found: " + datasetId));
        Instant now = Instant.now();
        return caseStore.save(new EvalCase(
                UUID.randomUUID(), datasetId, question,
                expectedDocumentId, expectedChunkIndex, goldenAnswer, now, now
        ));
    }

    public EvalCase updateCase(UUID caseId, String question, UUID expectedDocumentId,
                                Integer expectedChunkIndex, String goldenAnswer) {
        EvalCase existing = caseStore.findById(caseId)
                .orElseThrow(() -> new IllegalArgumentException("Case not found: " + caseId));
        return caseStore.save(new EvalCase(
                caseId, existing.datasetId(),
                question == null ? existing.question() : question,
                expectedDocumentId, expectedChunkIndex, goldenAnswer,
                existing.createdAt(), Instant.now()
        ));
    }

    public List<EvalCase> listCases(UUID datasetId) {
        return caseStore.findByDatasetId(datasetId);
    }

    public void deleteCase(UUID caseId) {
        caseStore.findById(caseId)
                .orElseThrow(() -> new IllegalArgumentException("Case not found: " + caseId));
        caseStore.deleteById(caseId);
    }

    @Transactional
    public List<EvalCase> bulkImportCases(UUID datasetId, List<CaseImportItem> items) {
        datasetStore.findById(datasetId)
                .orElseThrow(() -> new IllegalArgumentException("Dataset not found: " + datasetId));
        caseStore.deleteByDatasetId(datasetId);
        Instant now = Instant.now();
        List<EvalCase> cases = items.stream().map(item -> new EvalCase(
                UUID.randomUUID(), datasetId, item.question(),
                item.expectedDocumentId(), item.expectedChunkIndex(),
                item.goldenAnswer(), now, now
        )).toList();
        return caseStore.saveAll(cases);
    }

    public List<Map<String, Object>> exportCases(UUID datasetId) {
        return caseStore.findByDatasetId(datasetId).stream()
                .map(c -> Map.<String, Object>of(
                        "id", c.id().toString(),
                        "question", c.question(),
                        "expectedDocumentId", c.expectedDocumentId() == null ? null : c.expectedDocumentId().toString(),
                        "expectedChunkIndex", c.expectedChunkIndex(),
                        "goldenAnswer", c.goldenAnswer()
                ))
                .toList();
    }

    public record CaseImportItem(
            String question,
            UUID expectedDocumentId,
            Integer expectedChunkIndex,
            String goldenAnswer
    ) {}
}
