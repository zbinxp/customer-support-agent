package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.EvalCase;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvalCaseStore {

    EvalCase save(EvalCase evalCase);

    Optional<EvalCase> findById(UUID id);

    List<EvalCase> findByDatasetId(UUID datasetId);

    void deleteById(UUID id);

    void deleteByDatasetId(UUID datasetId);

    List<EvalCase> saveAll(List<EvalCase> cases);
}
