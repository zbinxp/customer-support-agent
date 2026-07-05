package com.example.agentbackend.store;

import com.example.agentbackend.domain.AuditLog;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

@Repository
public class InMemoryAuditLogStore {

    private final ConcurrentLinkedQueue<AuditLog> logs = new ConcurrentLinkedQueue<>();

    public AuditLog save(AuditLog auditLog) {
        logs.add(auditLog);
        return auditLog;
    }

    public List<AuditLog> findAll() {
        return logs.stream()
                .sorted(Comparator.comparing(AuditLog::createdAt))
                .toList();
    }

    public List<AuditLog> findByRunId(UUID runId) {
        return logs.stream()
                .filter(log -> runId.equals(log.runId()))
                .sorted(Comparator.comparing(AuditLog::createdAt))
                .toList();
    }
}
