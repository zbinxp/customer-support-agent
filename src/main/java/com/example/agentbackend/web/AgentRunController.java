package com.example.agentbackend.web;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.domain.RunEvent;
import com.example.agentbackend.domain.ToolCall;
import com.example.agentbackend.service.AgentRunStateException;
import com.example.agentbackend.service.AgentRunNotFoundException;
import com.example.agentbackend.service.AgentRunQueryService;
import com.example.agentbackend.service.AgentRunReport;
import com.example.agentbackend.service.AgentRunReportService;
import com.example.agentbackend.service.ToolApprovalService;
import com.example.agentbackend.service.RunEventStreamService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/agent-runs")
public class AgentRunController {

    private final AgentRunQueryService agentRunQueryService;
    private final AgentRunReportService agentRunReportService;
    private final ToolApprovalService toolApprovalService;
    private final RunEventStreamService runEventStreamService;

    public AgentRunController(
            AgentRunQueryService agentRunQueryService,
            AgentRunReportService agentRunReportService,
            ToolApprovalService toolApprovalService,
            RunEventStreamService runEventStreamService
    ) {
        this.agentRunQueryService = agentRunQueryService;
        this.agentRunReportService = agentRunReportService;
        this.toolApprovalService = toolApprovalService;
        this.runEventStreamService = runEventStreamService;
    }

    @GetMapping("/{runId}")
    public AgentRunResponse getRun(@PathVariable UUID runId) {
        AgentRun run = agentRunQueryService.getRun(runId);
        return AgentRunResponse.from(run, agentRunReportService.createReport(run));
    }

    @GetMapping
    public List<AgentRunSummaryResponse> listRecentRuns(@RequestParam(defaultValue = "5") int limit) {
        return agentRunQueryService.findRecent(limit).stream()
                .map(AgentRunSummaryResponse::from)
                .toList();
    }

    @GetMapping(value = "/{runId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamEvents(@PathVariable UUID runId) {
        return runEventStreamService.replayEvents(runId);
    }

    @PostMapping("/{runId}/approve")
    public AgentRunResponse approve(@PathVariable UUID runId) {
        AgentRun run = toolApprovalService.approve(runId);
        return AgentRunResponse.from(run, agentRunReportService.createReport(run));
    }

    @ExceptionHandler(AgentRunNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse handleNotFound(AgentRunNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(AgentRunStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse handleInvalidState(AgentRunStateException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    public record AgentRunResponse(
            UUID id,
            UUID conversationId,
            String userId,
            String status,
            String userInput,
            String finalAnswer,
            List<ToolCall> toolCalls,
            ModelUsage usage,
            List<RunEvent> events,
            AgentRunReport report,
            Instant createdAt,
            Instant completedAt
    ) {
        static AgentRunResponse from(AgentRun run, AgentRunReport report) {
            return new AgentRunResponse(
                    run.id(),
                    run.conversationId(),
                    run.userId(),
                    run.status().name(),
                    run.userInput(),
                    run.finalAnswer(),
                    run.toolCalls(),
                    run.usage(),
                    run.events(),
                    report,
                    run.createdAt(),
                    run.completedAt()
            );
        }
    }

    public record ErrorResponse(String message) {
    }

    public record AgentRunSummaryResponse(
            UUID id,
            UUID conversationId,
            String userId,
            String status,
            String userInput,
            String finalAnswer,
            ModelUsage usage,
            Instant createdAt,
            Instant completedAt
    ) {
        static AgentRunSummaryResponse from(AgentRun run) {
            return new AgentRunSummaryResponse(
                    run.id(),
                    run.conversationId(),
                    run.userId(),
                    run.status().name(),
                    run.userInput(),
                    run.finalAnswer(),
                    run.usage(),
                    run.createdAt(),
                    run.completedAt()
            );
        }
    }
}
