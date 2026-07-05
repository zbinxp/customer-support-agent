package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.RunEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

@Service
public class RunEventStreamService {

    private static final long REPLAY_TIMEOUT_MS = 30_000L;

    private final AgentRunQueryService agentRunQueryService;

    public RunEventStreamService(AgentRunQueryService agentRunQueryService) {
        this.agentRunQueryService = agentRunQueryService;
    }

    public SseEmitter replayEvents(java.util.UUID runId) {
        AgentRun run = agentRunQueryService.getRun(runId);
        SseEmitter emitter = new SseEmitter(REPLAY_TIMEOUT_MS);

        try {
            for (RunEvent event : run.events()) {
                emitter.send(SseEmitter.event()
                        .id(event.id().toString())
                        .name(event.type().name())
                        .data(event));
            }
            emitter.complete();
        } catch (IOException | RuntimeException exception) {
            emitter.completeWithError(exception);
        }

        return emitter;
    }
}
