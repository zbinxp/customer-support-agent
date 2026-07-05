package com.example.agentbackend.web;

import com.example.agentbackend.tool.ToolDefinition;
import com.example.agentbackend.tool.ToolApprovalRequiredException;
import com.example.agentbackend.tool.ToolExecutionException;
import com.example.agentbackend.tool.ToolExecutionRequest;
import com.example.agentbackend.tool.ToolExecutionResult;
import com.example.agentbackend.tool.ToolNotFoundException;
import com.example.agentbackend.tool.ToolPermissionDeniedException;
import com.example.agentbackend.tool.ToolRegistry;
import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.service.AgentRunStateException;
import com.example.agentbackend.service.ToolApprovalService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/tools")
public class ToolController {

    private final ToolRegistry toolRegistry;
    private final ToolApprovalService toolApprovalService;

    public ToolController(ToolRegistry toolRegistry, ToolApprovalService toolApprovalService) {
        this.toolRegistry = toolRegistry;
        this.toolApprovalService = toolApprovalService;
    }

    @GetMapping
    public List<ToolDefinition> listTools() {
        return toolRegistry.listTools();
    }

    @GetMapping("/{toolName}")
    public ToolDefinition getTool(@PathVariable String toolName) {
        return toolRegistry.getTool(toolName);
    }

    @PostMapping("/{toolName}/execute")
    public ToolExecutionResult executeTool(
            @PathVariable String toolName,
            @Valid @RequestBody ExecuteToolRequest request
    ) {
        return toolRegistry.execute(toolName, new ToolExecutionRequest(
                request.runId(),
                request.tenantId(),
                request.userId(),
                request.permissions(),
                request.input()
        ));
    }

    @PostMapping("/{toolName}/approval-requests")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApprovalRequestResponse requestApproval(
            @PathVariable String toolName,
            @Valid @RequestBody ExecuteToolRequest request
    ) {
        AgentRun run = toolApprovalService.requestApproval(toolName, new ToolExecutionRequest(
                request.runId(),
                request.tenantId(),
                request.userId(),
                request.permissions(),
                request.input()
        ));
        return new ApprovalRequestResponse(run.id(), run.status().name());
    }

    @ExceptionHandler(ToolNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse handleNotFound(ToolNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ToolPermissionDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ErrorResponse handlePermissionDenied(ToolPermissionDeniedException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ToolExecutionException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleToolExecution(ToolExecutionException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ToolApprovalRequiredException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse handleApprovalRequired(ToolApprovalRequiredException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(AgentRunStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse handleAgentRunState(AgentRunStateException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    public record ExecuteToolRequest(
            UUID runId,
            @NotBlank String tenantId,
            @NotBlank String userId,
            Set<String> permissions,
            Map<String, Object> input
    ) {
        public ExecuteToolRequest {
            permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
            input = input == null ? Map.of() : Map.copyOf(input);
        }
    }

    public record ApprovalRequestResponse(
            UUID runId,
            String status
    ) {
    }

    public record ErrorResponse(String message) {
    }
}
