package com.example.agentbackend.tool;

public class ToolTimeoutException extends ToolExecutionException {

    public ToolTimeoutException(String toolName, long timeoutMs) {
        super("Tool " + toolName + " timed out after " + timeoutMs + "ms");
    }
}
