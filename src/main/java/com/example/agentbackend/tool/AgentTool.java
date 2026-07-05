package com.example.agentbackend.tool;

import com.example.agentbackend.domain.ToolRiskLevel;

import java.util.Set;

public interface AgentTool<I, O> {
    String name();

    String description();

    Class<I> inputType();

    ToolRiskLevel riskLevel();

    Set<String> requiredPermissions();

    O execute(I input, ToolExecutionContext context);
}
