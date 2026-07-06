package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.EvalRun;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvalRunStore {

    EvalRun save(EvalRun run);

    Optional<EvalRun> findById(UUID id);

    List<EvalRun> findByDatasetId(UUID datasetId);

    List<EvalRun> findAll(String tenantId, UUID datasetId, String status,
                          String from, String to, String sort, int page, int size);

    int countAll(String tenantId, UUID datasetId, String status, String from, String to);

    Optional<EvalRun> findRunningByDatasetId(UUID datasetId);

    void deleteById(UUID id);
}
