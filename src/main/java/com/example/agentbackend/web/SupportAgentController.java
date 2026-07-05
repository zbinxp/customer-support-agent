package com.example.agentbackend.web;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.workflow.SupportAgentWorkflowResult;
import com.example.agentbackend.workflow.SupportAgentWorkflowService;
import com.example.agentbackend.workflow.WorkflowNodeResult;
import com.example.agentbackend.workflow.support.ChildWorkflowExecution;
import com.example.agentbackend.workflow.support.SupportAgentOrchestrator;
import com.example.agentbackend.workflow.support.SupportAgentRequest;
import com.example.agentbackend.workflow.support.SupportAgentResult;
import com.example.agentbackend.workflow.support.SupportIntent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/support-agent")
public class SupportAgentController {

    private final SupportAgentWorkflowService supportAgentWorkflowService;
    private final SupportAgentOrchestrator supportAgentOrchestrator;

    public SupportAgentController(
            SupportAgentWorkflowService supportAgentWorkflowService,
            SupportAgentOrchestrator supportAgentOrchestrator
    ) {
        this.supportAgentWorkflowService = supportAgentWorkflowService;
        this.supportAgentOrchestrator = supportAgentOrchestrator;
    }

    @PostMapping("/runs")
    @ResponseStatus(HttpStatus.CREATED)
    public SupportAgentRunResponse run(@Valid @RequestBody SupportAgentRunRequest request) {
        return SupportAgentRunResponse.from(supportAgentWorkflowService.run(
                request.tenantId(),
                request.userId(),
                request.permissions(),
                request.question(),
                request.orderId()
        ));
    }

    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public SupportAgentMessageResponse message(@Valid @RequestBody SupportAgentMessageRequest request) {
        return SupportAgentMessageResponse.from(supportAgentOrchestrator.run(new SupportAgentRequest(
                request.tenantId(),
                request.userId(),
                request.conversationId(),
                request.message(),
                request.slots(),
                request.permissions()
        )));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleBadRequest(IllegalArgumentException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    public record SupportAgentRunRequest(
            @NotBlank String tenantId,
            @NotBlank String userId,
            Set<String> permissions,
            @NotBlank String question,
            @NotBlank String orderId
    ) {
        public SupportAgentRunRequest {
            permissions = permissions == null ? Set.of() : permissions;
        }
    }

    public record SupportAgentMessageRequest(
            @NotBlank String tenantId,
            @NotBlank String userId,
            UUID conversationId,
            @NotBlank String message,
            Map<String, Object> slots,
            Set<String> permissions
    ) {
        public SupportAgentMessageRequest {
            slots = slots == null ? Map.of() : slots;
            permissions = permissions == null ? Set.of() : permissions;
        }
    }

    public record SupportAgentRunResponse(
            UUID runId,
            String status,
            String finalAnswer,
            ModelUsage usage,
            Instant createdAt,
            Instant completedAt,
            List<WorkflowNodeResult> nodes
    ) {
        static SupportAgentRunResponse from(SupportAgentWorkflowResult result) {
            AgentRun run = result.agentRun();
            return new SupportAgentRunResponse(
                    run.id(),
                    run.status().name(),
                    run.finalAnswer(),
                    run.usage(),
                    run.createdAt(),
                    run.completedAt(),
                    result.nodes()
            );
        }
    }

    public record SupportAgentMessageResponse(
            UUID runId,
            String status,
            String intent,
            String workflow,
            String finalAnswer,
            ModelUsage usage,
            Instant createdAt,
            Instant completedAt,
            List<WorkflowNodeResult> nodes,
            List<SupportIntent> intents,
            List<ChildWorkflowExecution> childWorkflowExecutions,
            List<Map<String, Object>> citations
    ) {
        static SupportAgentMessageResponse from(SupportAgentResult result) {
            AgentRun run = result.agentRun();
            return new SupportAgentMessageResponse(
                    run.id(),
                    run.status().name(),
                    result.intents().isEmpty() ? "UNKNOWN" : result.intents().get(0).type().name(),
                    result.workflow(),
                    run.finalAnswer(),
                    run.usage(),
                    run.createdAt(),
                    run.completedAt(),
                    result.nodes(),
                    result.intents(),
                    result.childExecutions(),
                    citations(run)
            );
        }

        @SuppressWarnings("unchecked")
        private static List<Map<String, Object>> citations(AgentRun run) {
            Object factsValue = run.context().get("facts");
            if (factsValue instanceof Map<?, ?> facts && facts.get("citations") instanceof List<?> citations) {
                return (List<Map<String, Object>>) citations;
            }
            return List.of();
        }
    }

    public record ErrorResponse(String message) {
    }
}
