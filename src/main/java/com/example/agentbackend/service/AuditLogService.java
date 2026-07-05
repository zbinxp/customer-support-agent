package com.example.agentbackend.service;

import com.example.agentbackend.domain.AuditLog;
import com.example.agentbackend.domain.ToolRiskLevel;
import com.example.agentbackend.security.SensitiveDataSanitizer;
import com.example.agentbackend.store.InMemoryAuditLogStore;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AuditLogService {

    private final InMemoryAuditLogStore auditLogStore;
    private final SensitiveDataSanitizer sanitizer;

    public AuditLogService(InMemoryAuditLogStore auditLogStore, SensitiveDataSanitizer sanitizer) {
        this.auditLogStore = auditLogStore;
        this.sanitizer = sanitizer;
    }

    public AuditLog recordToolAudit(
            UUID runId,
            String userId,
            String toolName,
            ToolRiskLevel riskLevel,
            String status,
            Map<String, Object> details
    ) {
        return auditLogStore.save(new AuditLog(
                UUID.randomUUID(),
                runId,
                userId,
                "TOOL_EXECUTE",
                "TOOL",
                toolName,
                status,
                Map.of(
                        "toolName", toolName,
                        "riskLevel", riskLevel.name(),
                        "details", sanitizer.sanitize(details)
                ),
                Instant.now()
        ));
    }

    public List<AuditLog> findAll() {
        return auditLogStore.findAll();
    }

    public List<AuditLog> findByRunId(UUID runId) {
        return auditLogStore.findByRunId(runId);
    }
}
