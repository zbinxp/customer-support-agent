package com.example.agentbackend.store;

import com.example.agentbackend.domain.Conversation;
import com.example.agentbackend.service.ConversationSummary;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationStore {
    Conversation save(Conversation conversation);
    Optional<Conversation> findById(UUID id);
    List<ConversationSummary> findByTenantId(String tenantId);
    void deleteById(UUID id);
}
