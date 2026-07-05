package com.example.agentbackend.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record ModelUsage(
        String provider,
        String model,
        int inputTokens,
        int outputTokens,
        long latencyMs
) {
    @JsonIgnore
    public int totalTokens() {
        return inputTokens + outputTokens;
    }

    @JsonIgnore
    public int getTotalTokens() {
        return totalTokens();
    }
}
