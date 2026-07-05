package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.domain.RunEvent;
import com.example.agentbackend.domain.RunEventType;
import com.example.agentbackend.domain.ToolCall;
import com.example.agentbackend.workflow.WorkflowNodeResult;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class AgentRunReportService {

    public AgentRunReport createReport(AgentRun run) {
        return new AgentRunReport(
                run.id(),
                run.status().name(),
                stringValue(run.context().get("workflow"), ""),
                durationMs(run.createdAt(), terminalTime(run)),
                tokenUsage(run.usage()),
                steps(run),
                tools(run),
                failure(run)
        );
    }

    private AgentRunReport.TokenUsageSummary tokenUsage(ModelUsage usage) {
        if (usage == null) {
            return new AgentRunReport.TokenUsageSummary("", "", 0, 0, 0, 0);
        }
        return new AgentRunReport.TokenUsageSummary(
                usage.provider(),
                usage.model(),
                usage.inputTokens(),
                usage.outputTokens(),
                usage.totalTokens(),
                usage.latencyMs()
        );
    }

    private List<AgentRunReport.StepSummary> steps(AgentRun run) {
        List<AgentRunReport.StepSummary> nodeSteps = nodeSteps(run.context().get("nodes"));
        if (!nodeSteps.isEmpty()) {
            return nodeSteps;
        }
        return eventSteps(run.events());
    }

    private List<AgentRunReport.StepSummary> nodeSteps(Object nodesValue) {
        if (!(nodesValue instanceof List<?> nodes)) {
            return List.of();
        }
        List<AgentRunReport.StepSummary> steps = new ArrayList<>();
        for (Object node : nodes) {
            if (node instanceof WorkflowNodeResult result) {
                steps.add(new AgentRunReport.StepSummary(
                        result.nodeName(),
                        result.status(),
                        result.latencyMs(),
                        result.input(),
                        result.output()
                ));
            } else if (node instanceof Map<?, ?> map) {
                steps.add(new AgentRunReport.StepSummary(
                        stringValue(map.get("nodeName"), stringValue(map.get("name"), "")),
                        stringValue(map.get("status"), ""),
                        longValue(map.get("latencyMs")),
                        objectMap(map.get("input")),
                        objectMap(map.get("output"))
                ));
            }
        }
        return steps.stream()
                .filter(step -> !step.name().isBlank())
                .toList();
    }

    private List<AgentRunReport.StepSummary> eventSteps(List<RunEvent> events) {
        if (events == null || events.isEmpty()) {
            return List.of();
        }
        List<AgentRunReport.StepSummary> steps = new ArrayList<>();
        for (RunEvent event : events) {
            if (event.type() == RunEventType.WORKFLOW_NODE_COMPLETED) {
                steps.add(new AgentRunReport.StepSummary(
                        stringValue(event.payload().get("node"), event.message()),
                        stringValue(event.payload().get("status"), "COMPLETED"),
                        longValue(event.payload().get("latencyMs")),
                        Map.of(),
                        Map.of("workflow", stringValue(event.payload().get("workflow"), ""))
                ));
            } else if (event.type() == RunEventType.RUN_COMPLETED || event.type() == RunEventType.RUN_FAILED) {
                steps.add(new AgentRunReport.StepSummary(
                        event.type().name(),
                        event.type() == RunEventType.RUN_FAILED ? "FAILED" : "COMPLETED",
                        0,
                        Map.of(),
                        event.payload()
                ));
            }
        }
        return steps;
    }

    private List<AgentRunReport.ToolSummary> tools(AgentRun run) {
        Map<String, AgentRunReport.ToolSummary> summaries = new LinkedHashMap<>();
        for (ToolCall toolCall : nullSafe(run.toolCalls())) {
            summaries.put(toolCall.toolName(), new AgentRunReport.ToolSummary(
                    toolCall.toolName(),
                    toolCall.status().name(),
                    toolCall.riskLevel().name(),
                    durationMs(toolCall.requestedAt(), toolCall.completedAt()),
                    nullToBlank(toolCall.errorMessage())
            ));
        }
        for (AgentRunReport.StepSummary step : nodeSteps(run.context().get("nodes"))) {
            Object toolName = step.output().get("toolName");
            if (toolName != null && !summaries.containsKey(toolName.toString())) {
                summaries.put(toolName.toString(), new AgentRunReport.ToolSummary(
                        toolName.toString(),
                        step.status(),
                        "",
                        longValue(step.output().get("durationMs")),
                        ""
                ));
            }
        }
        return List.copyOf(summaries.values());
    }

    private AgentRunReport.FailureSummary failure(AgentRun run) {
        Map<String, Object> facts = objectMap(run.context().get("facts"));
        String failureType = stringValue(facts.get("failureType"), "");
        if (!failureType.isBlank()) {
            return new AgentRunReport.FailureSummary(
                    failureType,
                    stringValue(facts.get("failureMessage"), ""),
                    booleanValue(facts.get("recoverable"))
            );
        }
        for (RunEvent event : nullSafe(run.events())) {
            if (event.type() == RunEventType.RUN_FAILED) {
                return new AgentRunReport.FailureSummary(
                        stringValue(event.payload().get("failureType"), "UNKNOWN_FAILURE"),
                        stringValue(event.payload().get("failureMessage"), event.message()),
                        booleanValue(event.payload().get("recoverable"))
                );
            }
        }
        return null;
    }

    private Instant terminalTime(AgentRun run) {
        if (run.completedAt() != null) {
            return run.completedAt();
        }
        return run.updatedAt();
    }

    private long durationMs(Instant startedAt, Instant endedAt) {
        if (startedAt == null || endedAt == null) {
            return 0;
        }
        return Math.max(1, Duration.between(startedAt, endedAt).toMillis());
    }

    private Map<String, Object> objectMap(Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() != null) {
                result.put(entry.getKey().toString(), entry.getValue());
            }
        }
        return Map.copyOf(result);
    }

    private String stringValue(Object value, String defaultValue) {
        return value == null ? defaultValue : value.toString();
    }

    private long longValue(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? 0 : Long.parseLong(value.toString());
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private boolean booleanValue(Object value) {
        if (value instanceof Boolean booleanValue) {
            return booleanValue;
        }
        return Boolean.parseBoolean(Objects.toString(value, "false"));
    }

    private String nullToBlank(String value) {
        return value == null ? "" : value;
    }

    private <T> List<T> nullSafe(List<T> values) {
        return values == null ? List.of() : values;
    }
}
