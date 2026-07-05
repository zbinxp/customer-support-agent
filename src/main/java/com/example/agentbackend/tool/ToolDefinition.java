package com.example.agentbackend.tool;

import com.example.agentbackend.domain.ToolRiskLevel;

import java.util.Set;

public record ToolDefinition(
        String name,
        String description,
        String inputType,
        ToolRiskLevel riskLevel,
        Set<String> requiredPermissions
) {
    static ToolDefinition from(AgentTool<?, ?> tool) {
        return new ToolDefinition(
                tool.name(),
                tool.description(),
                tool.inputType().getSimpleName(),
                tool.riskLevel(),
                tool.requiredPermissions()
        );
    }
}
