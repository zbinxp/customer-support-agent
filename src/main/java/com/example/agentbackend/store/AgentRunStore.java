package com.example.agentbackend.store;

import com.example.agentbackend.domain.AgentRun;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentRunStore {

    AgentRun save(AgentRun run);

    Optional<AgentRun> findById(UUID id);

    List<AgentRun> findRecent(int limit);
}
