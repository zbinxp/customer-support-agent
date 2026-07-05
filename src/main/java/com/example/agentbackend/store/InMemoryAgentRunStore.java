package com.example.agentbackend.store;

import com.example.agentbackend.domain.AgentRun;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
@ConditionalOnProperty(
        name = "agent.store.agent-run",
        havingValue = "memory",
        matchIfMissing = true
)
public class InMemoryAgentRunStore implements AgentRunStore {

    private final ConcurrentMap<UUID, AgentRun> runs = new ConcurrentHashMap<>();

    @Override
    public AgentRun save(AgentRun run) {
        runs.put(run.id(), run);
        return run;
    }

    @Override
    public Optional<AgentRun> findById(UUID id) {
        return Optional.ofNullable(runs.get(id));
    }

    @Override
    public List<AgentRun> findRecent(int limit) {
        return runs.values().stream()
                .sorted(Comparator.comparing(AgentRun::createdAt).reversed())
                .limit(Math.max(0, limit))
                .toList();
    }
}
