package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.EvalDataset;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvalDatasetStore {

    EvalDataset save(EvalDataset dataset);

    Optional<EvalDataset> findById(UUID id);

    List<EvalDataset> findByTenantId(String tenantId);

    void deleteById(UUID id);
}
