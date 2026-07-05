package com.example.agentbackend.model;

import com.example.agentbackend.domain.ModelUsage;

public record ChatModelResponse(
        String content,
        ModelUsage usage
) {
}
