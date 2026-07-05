package com.example.agentbackend.workflow.support;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.domain.RunEvent;
import com.example.agentbackend.domain.RunEventType;
import com.example.agentbackend.domain.ToolCall;
import com.example.agentbackend.domain.ToolCallStatus;
import com.example.agentbackend.domain.ToolRiskLevel;
import com.example.agentbackend.service.AgentMetricsService;
import com.example.agentbackend.store.AgentRunStore;
import com.example.agentbackend.tool.ToolExecutionException;
import com.example.agentbackend.tool.ToolPermissionDeniedException;
import com.example.agentbackend.tool.ToolTimeoutException;
import com.example.agentbackend.workflow.WorkflowNodeResult;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class SupportAgentOrchestrator {

    public static final String AGENT_NAME = "support-agent";
    private static final String LEGACY_WORKFLOW_HINT = "legacyCustomerSupportWorkflow";

    private final SupportIntentAnalysisService intentAnalysisService;
    private final WorkflowRouter workflowRouter;
    private final AgentRunStore agentRunStore;
    private final ChildWorkflowExecutionStore childWorkflowExecutionStore;
    private final AgentMetricsService agentMetricsService;

    public SupportAgentOrchestrator(
            SupportIntentAnalysisService intentAnalysisService,
            WorkflowRouter workflowRouter,
            AgentRunStore agentRunStore,
            ChildWorkflowExecutionStore childWorkflowExecutionStore,
            AgentMetricsService agentMetricsService
    ) {
        this.intentAnalysisService = intentAnalysisService;
        this.workflowRouter = workflowRouter;
        this.agentRunStore = agentRunStore;
        this.childWorkflowExecutionStore = childWorkflowExecutionStore;
        this.agentMetricsService = agentMetricsService;
    }

    public SupportAgentResult run(SupportAgentRequest request) {
        Instant startedAt = Instant.now();
        UUID runId = UUID.randomUUID();
        List<RunEvent> events = new ArrayList<>();
        List<WorkflowNodeResult> allNodes = new ArrayList<>();
        List<ChildWorkflowExecution> childExecutions = new ArrayList<>();
        events.add(runEvent(runId, RunEventType.RUN_STARTED, "Support agent run started", Map.of("agent", AGENT_NAME)));

        AgentRun runningRun = new AgentRun(
                runId,
                request.conversationId(),
                request.userId(),
                AgentRunStatus.RUNNING,
                request.message(),
                null,
                List.of(),
                List.copyOf(events),
                null,
                Map.of("agent", AGENT_NAME, "input", inputMap(request)),
                startedAt,
                startedAt,
                null
        );
        agentRunStore.save(runningRun);

        SupportIntentAnalysisService.IntentAnalysisResult analysis = intentAnalysisService.analyze(request);
        List<SupportIntent> intents = normalizeIntents(request, analysis);
        events.add(runEvent(runId, RunEventType.MODEL_CALL_COMPLETED, "Intent analysis completed", Map.of(
                "intentCount", intents.size(),
                "fallbackUsed", analysis.trace().getOrDefault("fallbackUsed", false)
        )));

        if (analysis.needsClarification() && !isLegacyRequest(request)) {
            Instant completedAt = Instant.now();
            String answer = "我需要更多信息才能继续处理。请补充订单号、问题类型或希望我执行的动作。";
            AgentRun clarifiedRun = completeRun(
                    runningRun,
                    AgentRunStatus.COMPLETED,
                    answer,
                    List.of(),
                    append(events, runEvent(runId, RunEventType.RUN_COMPLETED, "Clarification requested", Map.of("reason", "low_confidence_intent"))),
                    contextMap(request, "clarification-workflow", intents, analysis.trace(), Map.of(), allNodes, childExecutions),
                    startedAt,
                    completedAt
            );
            agentRunStore.save(clarifiedRun);
            agentMetricsService.recordAgentRun(clarifiedRun.status(), Duration.between(startedAt, completedAt));
            return new SupportAgentResult(clarifiedRun, intents, "clarification-workflow", allNodes, childExecutions);
        }

        try {
            List<String> finalAnswers = new ArrayList<>();
            Map<String, Object> mergedFacts = new LinkedHashMap<>();
            AgentRun pausedRun = null;
            String lastWorkflowName = "";
            SupportAgentContext baseContext = new SupportAgentContext(
                    runId,
                    request.tenantId(),
                    request.userId(),
                    request.conversationId(),
                    request.message(),
                    request.permissions(),
                    request.slots(),
                    Map.of(),
                    List.of()
            );

            for (int i = 0; i < intents.size(); i++) {
                SupportIntent intent = intents.get(i);
                SupportWorkflow workflow = workflowRouter.route(intent);
                lastWorkflowName = workflow.name();
                Instant childStartedAt = Instant.now();
                ChildWorkflowExecution child = new ChildWorkflowExecution(
                        UUID.randomUUID(),
                        runId,
                        i,
                        workflow.name(),
                        intent.type(),
                        ChildWorkflowExecutionStatus.RUNNING,
                        Map.of("message", request.message(), "slots", request.slots(), "intent", intent),
                        Map.of(),
                        Map.of(),
                        null,
                        childStartedAt,
                        null,
                        childStartedAt,
                        childStartedAt
                );
                childWorkflowExecutionStore.save(child);

                WorkflowExecutionResult result = workflow.execute(baseContext.withFacts(mergedFacts), intent);
                allNodes.addAll(result.nodes());
                mergedFacts.putAll(result.context().facts());
                if (!result.finalAnswer().isBlank()) {
                    finalAnswers.add(result.finalAnswer());
                }
                events.addAll(nodeEvents(runId, workflow.name(), result.nodes()));

                Instant childCompletedAt = Instant.now();
                ChildWorkflowExecutionStatus childStatus = approvalRequired(result.context())
                        ? ChildWorkflowExecutionStatus.NEED_HUMAN_APPROVAL
                        : ChildWorkflowExecutionStatus.COMPLETED;
                child = new ChildWorkflowExecution(
                        child.id(),
                        child.parentRunId(),
                        child.sequenceIndex(),
                        child.workflowName(),
                        child.intentType(),
                        childStatus,
                        child.input(),
                        Map.of("finalAnswer", result.finalAnswer(), "trace", result.trace()),
                        result.context().facts(),
                        null,
                        child.startedAt(),
                        childCompletedAt,
                        child.createdAt(),
                        childCompletedAt
                );
                childWorkflowExecutionStore.save(child);
                childExecutions.add(child);

                if (childStatus == ChildWorkflowExecutionStatus.NEED_HUMAN_APPROVAL) {
                    pausedRun = pauseForApproval(
                            runningRun,
                            request,
                            intents,
                            analysis.trace(),
                            lastWorkflowName,
                            mergedFacts,
                            allNodes,
                            childExecutions,
                            events,
                            startedAt
                    );
                    break;
                }
            }

            if (pausedRun != null) {
                agentRunStore.save(pausedRun);
                agentMetricsService.recordAgentRun(pausedRun.status(), Duration.between(startedAt, pausedRun.updatedAt()));
                return new SupportAgentResult(pausedRun, intents, lastWorkflowName, allNodes, childExecutions);
            }

            Instant completedAt = Instant.now();
            String finalAnswer = String.join("\n\n", finalAnswers);
            AgentRun completedRun = completeRun(
                    runningRun,
                    AgentRunStatus.COMPLETED,
                    finalAnswer,
                    List.of(),
                    append(events, runEvent(runId, RunEventType.RUN_COMPLETED, "Support agent run completed", Map.of(
                            "agent", AGENT_NAME,
                            "childWorkflowCount", childExecutions.size()
                    ))),
                    contextMap(request, lastWorkflowName, intents, analysis.trace(), mergedFacts, allNodes, childExecutions),
                    startedAt,
                    completedAt
            );
            agentRunStore.save(completedRun);
            agentMetricsService.recordAgentRun(completedRun.status(), Duration.between(startedAt, completedAt));
            return new SupportAgentResult(completedRun, intents, lastWorkflowName, allNodes, childExecutions);
        } catch (RuntimeException exception) {
            Instant failedAt = Instant.now();
            Map<String, Object> failureFacts = Map.of(
                    "failureType", failureType(exception),
                    "failureMessage", exception.getMessage() == null ? "" : exception.getMessage(),
                    "recoverable", recoverable(exception)
            );
            AgentRun failedRun = completeRun(
                    runningRun,
                    AgentRunStatus.FAILED,
                    stableFailureAnswer(exception),
                    List.of(),
                    append(events, runEvent(runId, RunEventType.RUN_FAILED, "Support agent run failed", failureFacts)),
                    contextMap(request, "failed", intents, analysis.trace(), failureFacts, allNodes, childExecutions),
                    startedAt,
                    failedAt
            );
            agentRunStore.save(failedRun);
            agentMetricsService.recordAgentRun(failedRun.status(), Duration.between(startedAt, failedAt));
            if (!isLegacyRequest(request)) {
                return new SupportAgentResult(failedRun, intents, "failed", allNodes, childExecutions);
            }
            throw exception;
        }
    }

    private List<SupportIntent> normalizeIntents(
            SupportAgentRequest request,
            SupportIntentAnalysisService.IntentAnalysisResult analysis
    ) {
        if (isLegacyRequest(request)) {
            return List.of(new SupportIntent(
                    SupportIntentType.LOGISTICS_ISSUE,
                    1.0,
                    request.slots(),
                    "legacy_support_agent_workflow"
            ));
        }
        return analysis.intents();
    }

    private boolean isLegacyRequest(SupportAgentRequest request) {
        return Boolean.TRUE.equals(request.slots().get(LEGACY_WORKFLOW_HINT));
    }

    private boolean approvalRequired(SupportAgentContext context) {
        Object decisionValue = context.facts().get("ticketDecision");
        return decisionValue instanceof Map<?, ?> decision
                && "REQUEST_HUMAN_APPROVAL".equals(decision.get("action"));
    }

    private String stableFailureAnswer(RuntimeException exception) {
        if (exception instanceof ToolPermissionDeniedException) {
            return "当前账号缺少执行该操作所需的权限，我不会尝试绕过权限。请联系管理员开通权限后再试。";
        }
        if (exception instanceof ToolTimeoutException) {
            return "订单查询工具响应超时，暂时无法完成查询。请稍后重试，或转人工客服处理。";
        }
        if (exception instanceof ToolExecutionException) {
            return "工具执行失败，输入可能不完整或不合法。请检查订单号等信息后再试。";
        }
        if (exception instanceof IllegalArgumentException) {
            return "请求信息不完整，暂时无法继续处理。请补充订单号或问题类型后再试。";
        }
        return "处理请求时发生异常，请稍后重试或转人工客服处理。";
    }

    private String failureType(RuntimeException exception) {
        if (exception instanceof ToolPermissionDeniedException) {
            return "PERMISSION_DENIED";
        }
        if (exception instanceof ToolTimeoutException) {
            return "TOOL_TIMEOUT";
        }
        if (exception instanceof ToolExecutionException) {
            return "TOOL_EXECUTION_FAILED";
        }
        if (exception instanceof IllegalArgumentException) {
            return "INVALID_REQUEST";
        }
        return "UNKNOWN_FAILURE";
    }

    private boolean recoverable(RuntimeException exception) {
        return !(exception instanceof ToolPermissionDeniedException);
    }

    private AgentRun pauseForApproval(
            AgentRun baseRun,
            SupportAgentRequest request,
            List<SupportIntent> intents,
            Map<String, Object> intentTrace,
            String workflowName,
            Map<String, Object> facts,
            List<WorkflowNodeResult> nodes,
            List<ChildWorkflowExecution> childExecutions,
            List<RunEvent> events,
            Instant startedAt
    ) {
        @SuppressWarnings("unchecked")
        Map<String, Object> decision = (Map<String, Object>) facts.get("ticketDecision");
        @SuppressWarnings("unchecked")
        Map<String, Object> ticketDraft = (Map<String, Object>) decision.get("ticketDraft");
        Instant pausedAt = Instant.now();
        ToolCall pendingToolCall = new ToolCall(
                UUID.randomUUID(),
                baseRun.id(),
                "create_support_ticket",
                ToolRiskLevel.WRITE_REQUIRES_APPROVAL,
                ToolCallStatus.WAITING_APPROVAL,
                ticketDraft,
                Map.of(),
                null,
                pausedAt,
                null,
                null
        );
        Map<String, Object> pauseFacts = new LinkedHashMap<>(facts);
        pauseFacts.put("approvalRequired", true);
        pauseFacts.put("pendingToolName", "create_support_ticket");
        pauseFacts.put("ticketDraft", ticketDraft);

        Map<String, Object> runContext = new LinkedHashMap<>(contextMap(
                request,
                workflowName,
                intents,
                intentTrace,
                pauseFacts,
                nodes,
                childExecutions
        ));
        runContext.put("tenantId", request.tenantId());
        runContext.put("permissions", request.permissions());
        runContext.put("approvalType", "support_ticket_creation");
        runContext.put("resumeFromNode", "approval_resume");

        return new AgentRun(
                baseRun.id(),
                baseRun.conversationId(),
                baseRun.userId(),
                AgentRunStatus.NEED_HUMAN_APPROVAL,
                request.message(),
                "订单需要创建客服工单，已暂停等待人工审批。",
                List.of(pendingToolCall),
                append(events, runEvent(baseRun.id(), RunEventType.APPROVAL_REQUIRED, "Support workflow paused for human approval", Map.of(
                        "workflow", workflowName,
                        "toolName", "create_support_ticket"
                ))),
                new ModelUsage("workflow", workflowName, 0, estimateTokens("订单需要创建客服工单，已暂停等待人工审批。"), elapsedMs(startedAt, pausedAt)),
                Map.copyOf(runContext),
                baseRun.createdAt(),
                pausedAt,
                null
        );
    }

    private AgentRun completeRun(
            AgentRun baseRun,
            AgentRunStatus status,
            String finalAnswer,
            List<ToolCall> toolCalls,
            List<RunEvent> events,
            Map<String, Object> context,
            Instant startedAt,
            Instant endedAt
    ) {
        return new AgentRun(
                baseRun.id(),
                baseRun.conversationId(),
                baseRun.userId(),
                status,
                baseRun.userInput(),
                finalAnswer,
                toolCalls,
                events,
                new ModelUsage("workflow", context.getOrDefault("workflow", AGENT_NAME).toString(), 0, estimateTokens(finalAnswer), elapsedMs(startedAt, endedAt)),
                context,
                baseRun.createdAt(),
                endedAt,
                status == AgentRunStatus.COMPLETED || status == AgentRunStatus.FAILED ? endedAt : null
        );
    }

    private Map<String, Object> contextMap(
            SupportAgentRequest request,
            String workflow,
            List<SupportIntent> intents,
            Map<String, Object> intentTrace,
            Map<String, Object> facts,
            List<WorkflowNodeResult> nodes,
            List<ChildWorkflowExecution> childExecutions
    ) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("agent", AGENT_NAME);
        context.put("workflow", workflow);
        context.put("input", inputMap(request));
        context.put("intent", intents.isEmpty() ? Map.of() : intents.get(0));
        context.put("intents", intents);
        context.put("intentTrace", intentTrace);
        context.put("facts", facts);
        context.put("nodes", nodes);
        context.put("childWorkflowExecutions", childExecutions);
        if (facts.containsKey("ragTrace") || facts.containsKey("ragWorkflowTrace")) {
            context.put("retrievalTrace", facts.getOrDefault("ragTrace", facts.get("ragWorkflowTrace")));
        }
        return Map.copyOf(context);
    }

    private Map<String, Object> inputMap(SupportAgentRequest request) {
        return Map.of(
                "tenantId", request.tenantId(),
                "userId", request.userId(),
                "message", request.message(),
                "slots", request.slots()
        );
    }

    private List<RunEvent> nodeEvents(UUID runId, String workflowName, List<WorkflowNodeResult> nodes) {
        List<RunEvent> events = new ArrayList<>();
        for (WorkflowNodeResult node : nodes) {
            events.add(runEvent(runId, RunEventType.WORKFLOW_NODE_STARTED, "Workflow node started", Map.of(
                    "workflow", workflowName,
                    "node", node.nodeName()
            )));
            events.add(runEvent(runId, RunEventType.WORKFLOW_NODE_COMPLETED, "Workflow node completed", Map.of(
                    "workflow", workflowName,
                    "node", node.nodeName(),
                    "status", node.status(),
                    "latencyMs", node.latencyMs()
            )));
        }
        return events;
    }

    private RunEvent runEvent(UUID runId, RunEventType type, String message, Map<String, Object> payload) {
        return new RunEvent(UUID.randomUUID(), runId, type, message, payload, Instant.now());
    }

    private List<RunEvent> append(List<RunEvent> events, RunEvent event) {
        List<RunEvent> updated = new ArrayList<>(events);
        updated.add(event);
        return List.copyOf(updated);
    }

    private long elapsedMs(Instant startedAt, Instant endedAt) {
        return Math.max(1, Duration.between(startedAt, endedAt).toMillis());
    }

    private int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }
}
