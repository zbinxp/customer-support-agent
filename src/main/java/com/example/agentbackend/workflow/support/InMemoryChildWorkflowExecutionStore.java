package com.example.agentbackend.workflow.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
@ConditionalOnProperty(
        name = "agent.store.agent-run",
        havingValue = "memory",
        matchIfMissing = true
)
public class InMemoryChildWorkflowExecutionStore implements ChildWorkflowExecutionStore {

    private final ConcurrentMap<UUID, ChildWorkflowExecution> executions = new ConcurrentHashMap<>();

    @Override
    public ChildWorkflowExecution save(ChildWorkflowExecution execution) {
        executions.put(execution.id(), execution);
        return execution;
    }

    @Override
    public List<ChildWorkflowExecution> findByParentRunId(UUID parentRunId) {
        return executions.values().stream()
                .filter(execution -> execution.parentRunId().equals(parentRunId))
                .sorted(Comparator.comparingInt(ChildWorkflowExecution::sequenceIndex))
                .toList();
    }
}
