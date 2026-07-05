package com.example.agentbackend.tool;

import java.util.Set;

public class ToolPermissionDeniedException extends RuntimeException {

    public ToolPermissionDeniedException(String toolName, Set<String> missingPermissions) {
        super("Permission denied for tool " + toolName + ". Missing permissions: " + missingPermissions);
    }
}
