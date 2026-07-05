package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.store.AgentRunStore;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class AgentRunQueryService {

    private final AgentRunStore agentRunStore;

    public AgentRunQueryService(AgentRunStore agentRunStore) {
        this.agentRunStore = agentRunStore;
    }

    public AgentRun getRun(UUID runId) {
        return agentRunStore.findById(runId)
                .orElseThrow(() -> new AgentRunNotFoundException(runId));
    }

    public List<AgentRun> findRecent(int limit) {
        int normalizedLimit = Math.max(1, Math.min(limit, 20));
        return agentRunStore.findRecent(normalizedLimit);
    }
}
