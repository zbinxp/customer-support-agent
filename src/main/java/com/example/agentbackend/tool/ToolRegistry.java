package com.example.agentbackend.tool;

import com.example.agentbackend.domain.ToolRiskLevel;
import com.example.agentbackend.service.AgentMetricsService;
import com.example.agentbackend.service.AuditLogService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class ToolRegistry {

    private final Map<String, AgentTool<?, ?>> tools;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final AuditLogService auditLogService;
    private final AgentMetricsService agentMetricsService;

    public ToolRegistry(
            List<AgentTool<?, ?>> tools,
            ObjectMapper objectMapper,
            Validator validator,
            AuditLogService auditLogService,
            AgentMetricsService agentMetricsService
    ) {
        this.tools = tools.stream()
                .collect(Collectors.toUnmodifiableMap(AgentTool::name, Function.identity()));
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.auditLogService = auditLogService;
        this.agentMetricsService = agentMetricsService;
    }

    public List<ToolDefinition> listTools() {
        return tools.values().stream()
                .sorted(Comparator.comparing(AgentTool::name))
                .map(ToolDefinition::from)
                .toList();
    }

    public ToolDefinition getTool(String toolName) {
        return ToolDefinition.from(findTool(toolName));
    }

    public ToolExecutionResult execute(String toolName, ToolExecutionRequest request) {
        AgentTool<?, ?> tool = findTool(toolName);
        if (tool.riskLevel() != ToolRiskLevel.READ_ONLY) {
            long startedAt = System.nanoTime();
            auditLogService.recordToolAudit(
                    request.runId(),
                    request.userId(),
                    tool.name(),
                    tool.riskLevel(),
                    "APPROVAL_REQUIRED",
                    Map.of("input", request.input())
            );
            agentMetricsService.recordToolCall(
                    tool.name(),
                    tool.riskLevel(),
                    "APPROVAL_REQUIRED",
                    elapsed(startedAt)
            );
            throw new ToolApprovalRequiredException(toolName);
        }
        return executeApproved(toolName, request);
    }

    public void validateExecutableRequest(String toolName, ToolExecutionRequest request) {
        AgentTool<?, ?> tool = findTool(toolName);
        checkPermissions(tool, request);
        convertAndValidateInput(tool, request.input());
    }

    public ToolExecutionResult executeApproved(String toolName, ToolExecutionRequest request) {
        AgentTool<?, ?> tool = findTool(toolName);
        long startedAt = System.nanoTime();
        try {
            checkPermissions(tool, request);
            Object input = convertAndValidateInput(tool, request.input());
            Object output = executeTyped(tool, input, new ToolExecutionContext(
                    request.runId(),
                    request.tenantId(),
                    request.userId(),
                    request.permissions(),
                    Instant.now()
            ));
            long durationMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            auditLogService.recordToolAudit(
                    request.runId(),
                    request.userId(),
                    tool.name(),
                    tool.riskLevel(),
                    "SUCCEEDED",
                    Map.of(
                            "input", request.input(),
                            "output", output,
                            "durationMs", durationMs
                    )
            );
            agentMetricsService.recordToolCall(
                    tool.name(),
                    tool.riskLevel(),
                    "SUCCEEDED",
                    Duration.ofMillis(durationMs)
            );
            return new ToolExecutionResult(tool.name(), tool.riskLevel(), output, durationMs);
        } catch (RuntimeException exception) {
            long durationMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            auditLogService.recordToolAudit(
                    request.runId(),
                    request.userId(),
                    tool.name(),
                    tool.riskLevel(),
                    auditStatus(exception),
                    Map.of(
                            "input", request.input(),
                            "error", exception.getMessage(),
                            "durationMs", durationMs
                    )
            );
            agentMetricsService.recordToolCall(
                    tool.name(),
                    tool.riskLevel(),
                    auditStatus(exception),
                    Duration.ofMillis(durationMs)
            );
            throw exception;
        }
    }

    private Duration elapsed(long startedAt) {
        return Duration.ofNanos(System.nanoTime() - startedAt);
    }

    private String auditStatus(RuntimeException exception) {
        if (exception instanceof ToolPermissionDeniedException) {
            return "PERMISSION_DENIED";
        }
        if (exception instanceof ToolTimeoutException) {
            return "TOOL_TIMEOUT";
        }
        if (exception instanceof ToolExecutionException) {
            return "INVALID_INPUT";
        }
        return "FAILED";
    }

    private void checkPermissions(AgentTool<?, ?> tool, ToolExecutionRequest request) {
        Set<String> missingPermissions = tool.requiredPermissions().stream()
                .filter(permission -> !request.permissions().contains(permission))
                .collect(Collectors.toSet());
        if (!missingPermissions.isEmpty()) {
            throw new ToolPermissionDeniedException(tool.name(), missingPermissions);
        }
    }

    private AgentTool<?, ?> findTool(String toolName) {
        AgentTool<?, ?> tool = tools.get(toolName);
        if (tool == null) {
            throw new ToolNotFoundException(toolName);
        }
        return tool;
    }

    private Object convertAndValidateInput(AgentTool<?, ?> tool, Map<String, Object> rawInput) {
        Object input = objectMapper.convertValue(rawInput == null ? Map.of() : rawInput, tool.inputType());
        Set<ConstraintViolation<Object>> violations = validator.validate(input);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(violation -> violation.getPropertyPath() + " " + violation.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; "));
            throw new ToolExecutionException("Invalid input for tool " + tool.name() + ": " + details);
        }
        return input;
    }

    @SuppressWarnings("unchecked")
    private <I, O> O executeTyped(AgentTool<?, ?> tool, Object input, ToolExecutionContext context) {
        return ((AgentTool<I, O>) tool).execute((I) input, context);
    }
}
