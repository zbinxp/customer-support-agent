package com.example.agentbackend.store;

import com.example.agentbackend.domain.Conversation;
import com.example.agentbackend.service.ConversationSummary;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
@ConditionalOnProperty(name = "agent.store.conversation", havingValue = "in-memory")
public class InMemoryConversationStore implements ConversationStore {

    private final ConcurrentMap<UUID, Conversation> conversations = new ConcurrentHashMap<>();

    @Override
    public Conversation save(Conversation conversation) {
        conversations.put(conversation.id(), conversation);
        return conversation;
    }

    @Override
    public Optional<Conversation> findById(UUID id) {
        return Optional.ofNullable(conversations.get(id));
    }

    @Override
    public List<ConversationSummary> findByTenantId(String tenantId) {
        return conversations.values().stream()
                .filter(c -> c.tenantId().equals(tenantId))
                .map(c -> {
                    int msgCount = c.messages().size();
                    String lastPreview = msgCount > 0
                            ? c.messages().get(msgCount - 1).content().replaceAll("\\s+", " ").trim()
                            : "";
                    if (lastPreview.length() > 100) {
                        lastPreview = lastPreview.substring(0, 100) + "...";
                    }
                    return new ConversationSummary(
                            c.id(), c.tenantId(), c.userId(), c.title(),
                            msgCount, lastPreview, c.createdAt(), c.updatedAt()
                    );
                })
                .sorted(Comparator.comparing(ConversationSummary::updatedAt).reversed())
                .toList();
    }

    @Override
    public void deleteById(UUID id) {
        conversations.remove(id);
    }
}
