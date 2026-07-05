package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.domain.RunEvent;
import com.example.agentbackend.domain.RunEventType;
import com.example.agentbackend.domain.ToolCall;
import com.example.agentbackend.domain.ToolCallStatus;
import com.example.agentbackend.tool.ToolDefinition;
import com.example.agentbackend.tool.ToolExecutionRequest;
import com.example.agentbackend.tool.ToolExecutionResult;
import com.example.agentbackend.tool.ToolRegistry;
import com.example.agentbackend.tool.builtin.CreateSupportTicketTool;
import com.example.agentbackend.store.AgentRunStore;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class ToolApprovalService {

    private final ToolRegistry toolRegistry;
    private final AgentRunStore agentRunStore;
    private final AgentMetricsService agentMetricsService;
    private final ToolApprovalProperties approvalProperties;

    public ToolApprovalService(
            ToolRegistry toolRegistry,
            AgentRunStore agentRunStore,
            AgentMetricsService agentMetricsService,
            ToolApprovalProperties approvalProperties
    ) {
        this.toolRegistry = toolRegistry;
        this.agentRunStore = agentRunStore;
        this.agentMetricsService = agentMetricsService;
        this.approvalProperties = approvalProperties;
    }

    public AgentRun requestApproval(String toolName, ToolExecutionRequest request) {
        ToolDefinition definition = toolRegistry.getTool(toolName);
        if (definition.riskLevel() == com.example.agentbackend.domain.ToolRiskLevel.READ_ONLY) {
            throw new AgentRunStateException("Read-only tools do not require approval: " + toolName);
        }
        toolRegistry.validateExecutableRequest(toolName, request);

        UUID runId = request.runId() == null ? UUID.randomUUID() : request.runId();
        Instant now = Instant.now();
        ToolCall toolCall = new ToolCall(
                UUID.randomUUID(),
                runId,
                toolName,
                definition.riskLevel(),
                ToolCallStatus.WAITING_APPROVAL,
                request.input(),
                Map.of(),
                null,
                now,
                null,
                null
        );
        AgentRun run = new AgentRun(
                runId,
                null,
                request.userId(),
                AgentRunStatus.NEED_HUMAN_APPROVAL,
                "Approval requested for tool: " + toolName,
                null,
                List.of(toolCall),
                List.of(event(runId, RunEventType.APPROVAL_REQUIRED, "Human approval required", Map.of(
                        "toolName", toolName,
                        "riskLevel", definition.riskLevel().name()
                ))),
                null,
                Map.of(
                        "tenantId", request.tenantId(),
                        "permissions", request.permissions(),
                        "approvalExpiresAt", now.plus(approvalProperties.getTimeout()).toString()
                ),
                now,
                now,
                null
        );
        agentMetricsService.recordAgentRun(
                run.status(),
                Duration.between(run.createdAt(), run.updatedAt())
        );
        return agentRunStore.save(run);
    }

    public AgentRun approve(UUID runId) {
        AgentRun run = agentRunStore.findById(runId)
                .orElseThrow(() -> new AgentRunNotFoundException(runId));
        if (run.status() == AgentRunStatus.COMPLETED) {
            return run;
        }
        if (run.status() != AgentRunStatus.NEED_HUMAN_APPROVAL) {
            throw new AgentRunStateException("Agent run is not waiting for approval: " + runId);
        }
        ToolCall pendingCall = run.toolCalls().stream()
                .filter(toolCall -> toolCall.status() == ToolCallStatus.WAITING_APPROVAL)
                .findFirst()
                .orElseThrow(() -> new AgentRunStateException("No pending tool call found for run: " + runId));
        Instant approvedAt = Instant.now();
        if (isApprovalTimedOut(pendingCall, approvedAt)) {
            AgentRun timedOutRun = timedOutRun(run, pendingCall, approvedAt);
            agentMetricsService.recordAgentRun(
                    timedOutRun.status(),
                    Duration.between(timedOutRun.createdAt(), timedOutRun.updatedAt())
            );
            return agentRunStore.save(timedOutRun);
        }

        Set<String> permissions = permissions(run.context().get("permissions"));
        ToolExecutionRequest request = new ToolExecutionRequest(
                runId,
                (String) run.context().get("tenantId"),
                run.userId(),
                permissions,
                pendingCall.input()
        );

        ToolExecutionResult result = toolRegistry.executeApproved(pendingCall.toolName(), request);
        Instant completedAt = Instant.now();
        String finalAnswer = finalAnswer(run, pendingCall.toolName(), result.output());
        Map<String, Object> updatedContext = updatedContext(run.context(), result.output());
        ToolCall completedCall = new ToolCall(
                pendingCall.id(),
                pendingCall.runId(),
                pendingCall.toolName(),
                pendingCall.riskLevel(),
                ToolCallStatus.SUCCEEDED,
                pendingCall.input(),
                Map.of("result", result.output()),
                null,
                pendingCall.requestedAt(),
                approvedAt,
                completedAt
        );
        AgentRun completedRun = new AgentRun(
                run.id(),
                run.conversationId(),
                run.userId(),
                AgentRunStatus.COMPLETED,
                run.userInput(),
                finalAnswer,
                List.of(completedCall),
                append(run.events(), List.of(
                        event(runId, RunEventType.APPROVAL_GRANTED, "Human approval granted", Map.of("toolName", pendingCall.toolName())),
                        event(runId, RunEventType.TOOL_CALL_STARTED, "Tool call started", Map.of("toolName", pendingCall.toolName())),
                        event(runId, RunEventType.TOOL_CALL_COMPLETED, "Tool call completed", Map.of(
                                "toolName", pendingCall.toolName(),
                                "durationMs", result.durationMs()
                        )),
                        event(runId, RunEventType.RUN_COMPLETED, "Agent run completed", Map.of())
                )),
                run.usage(),
                updatedContext,
                run.createdAt(),
                completedAt,
                completedAt
        );
        agentMetricsService.recordAgentRun(
                completedRun.status(),
                Duration.between(completedRun.createdAt(), completedRun.completedAt())
        );
        return agentRunStore.save(completedRun);
    }

    private boolean isApprovalTimedOut(ToolCall pendingCall, Instant checkedAt) {
        Instant deadline = pendingCall.requestedAt().plus(approvalProperties.getTimeout());
        return !checkedAt.isBefore(deadline);
    }

    private AgentRun timedOutRun(AgentRun run, ToolCall pendingCall, Instant timedOutAt) {
        ToolCall failedCall = new ToolCall(
                pendingCall.id(),
                pendingCall.runId(),
                pendingCall.toolName(),
                pendingCall.riskLevel(),
                ToolCallStatus.FAILED,
                pendingCall.input(),
                Map.of(),
                "approval_timeout",
                pendingCall.requestedAt(),
                null,
                timedOutAt
        );
        Map<String, Object> updatedContext = new LinkedHashMap<>(run.context());
        updatedContext.put("approvalTimedOut", true);
        updatedContext.put("approvalTimedOutAt", timedOutAt.toString());
        updatedContext.put("approvalTimeout", approvalProperties.getTimeout().toString());
        return new AgentRun(
                run.id(),
                run.conversationId(),
                run.userId(),
                AgentRunStatus.FAILED,
                run.userInput(),
                "审批已超时，未执行工具：" + pendingCall.toolName(),
                List.of(failedCall),
                append(run.events(), List.of(
                        event(run.id(), RunEventType.RUN_FAILED, "Human approval timed out", Map.of(
                                "toolName", pendingCall.toolName(),
                                "timeout", approvalProperties.getTimeout().toString()
                        ))
                )),
                run.usage(),
                Map.copyOf(updatedContext),
                run.createdAt(),
                timedOutAt,
                timedOutAt
        );
    }

    private Set<String> permissions(Object value) {
        if (value == null) {
            return Set.of();
        }
        if (value instanceof Set<?> set) {
            return set.stream().map(Object::toString).collect(java.util.stream.Collectors.toSet());
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream().map(Object::toString).collect(java.util.stream.Collectors.toSet());
        }
        return Set.of(value.toString());
    }

    private String finalAnswer(AgentRun run, String toolName, Object output) {
        if ("customer-support-v1".equals(run.context().get("workflow"))
                && "support_ticket_creation".equals(run.context().get("approvalType"))
                && output instanceof CreateSupportTicketTool.Output ticket) {
            return "人工审批已通过，已创建客服工单 " + ticket.ticketId()
                    + "，关联订单 " + ticket.orderId()
                    + "，当前状态 " + ticket.status() + "。";
        }
        return "Approved and executed tool: " + toolName;
    }

    private Map<String, Object> updatedContext(Map<String, Object> currentContext, Object output) {
        Map<String, Object> updated = new LinkedHashMap<>(currentContext);
        updated.put("approvalResult", output);
        updated.put("approvalCompleted", true);
        if ("customer-support-v1".equals(currentContext.get("workflow"))
                && "support_ticket_creation".equals(currentContext.get("approvalType"))
                && output instanceof CreateSupportTicketTool.Output ticket) {
            updated.put("finalTicketId", ticket.ticketId());
        }
        return Map.copyOf(updated);
    }

    private RunEvent event(UUID runId, RunEventType type, String message, Map<String, Object> payload) {
        return new RunEvent(UUID.randomUUID(), runId, type, message, payload, Instant.now());
    }

    private List<RunEvent> append(List<RunEvent> current, List<RunEvent> items) {
        java.util.ArrayList<RunEvent> next = new java.util.ArrayList<>(current);
        next.addAll(items);
        return List.copyOf(next);
    }
}
