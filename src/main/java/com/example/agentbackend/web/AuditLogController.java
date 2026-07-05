package com.example.agentbackend.web;

import com.example.agentbackend.domain.AuditLog;
import com.example.agentbackend.service.AuditLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/audit-logs")
public class AuditLogController {

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping
    public List<AuditLog> listAuditLogs(@RequestParam(required = false) UUID runId) {
        if (runId == null) {
            return auditLogService.findAll();
        }
        return auditLogService.findByRunId(runId);
    }
}
