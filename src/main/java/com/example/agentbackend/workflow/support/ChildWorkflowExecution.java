package com.example.agentbackend.workflow.support;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ChildWorkflowExecution(
        UUID id,
        UUID parentRunId,
        int sequenceIndex,
        String workflowName,
        SupportIntentType intentType,
        ChildWorkflowExecutionStatus status,
        Map<String, Object> input,
        Map<String, Object> output,
        Map<String, Object> facts,
        String errorMessage,
        Instant startedAt,
        Instant completedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public ChildWorkflowExecution {
        input = input == null ? Map.of() : Map.copyOf(input);
        output = output == null ? Map.of() : Map.copyOf(output);
        facts = facts == null ? Map.of() : Map.copyOf(facts);
    }
}
