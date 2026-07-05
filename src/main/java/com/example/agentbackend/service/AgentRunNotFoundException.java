package com.example.agentbackend.service;

import java.util.UUID;

public class AgentRunNotFoundException extends RuntimeException {

    public AgentRunNotFoundException(UUID runId) {
        super("Agent run not found: " + runId);
    }
}
