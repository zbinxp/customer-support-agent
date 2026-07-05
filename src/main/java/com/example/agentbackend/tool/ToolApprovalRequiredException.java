package com.example.agentbackend.tool;

public class ToolApprovalRequiredException extends RuntimeException {

    public ToolApprovalRequiredException(String toolName) {
        super("Tool requires human approval before execution: " + toolName);
    }
}
