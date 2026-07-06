package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.EvalCaseResult;

import java.util.List;
import java.util.UUID;

public interface EvalCaseResultStore {

    EvalCaseResult save(EvalCaseResult result);

    List<EvalCaseResult> findByRunId(UUID runId);

    void deleteByRunId(UUID runId);
}
