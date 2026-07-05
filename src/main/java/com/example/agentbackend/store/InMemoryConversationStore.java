package com.example.agentbackend.store;

import com.example.agentbackend.domain.Conversation;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
public class InMemoryConversationStore {

    private final ConcurrentMap<UUID, Conversation> conversations = new ConcurrentHashMap<>();

    public Conversation save(Conversation conversation) {
        conversations.put(conversation.id(), conversation);
        return conversation;
    }

    public Optional<Conversation> findById(UUID id) {
        return Optional.ofNullable(conversations.get(id));
    }
}
