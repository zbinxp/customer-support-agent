package com.example.agentbackend.model;

import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.MessageRole;
import com.example.agentbackend.domain.ModelUsage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Comparator;

@Component
@ConditionalOnProperty(
        name = "agent.model.chat.provider",
        havingValue = "stub",
        matchIfMissing = true
)
public class StubModelClient implements ModelClient {

    private static final String PROVIDER = "stub";
    private static final String MODEL = "stub-chat-v1";

    @Override
    public ChatModelResponse chat(ChatModelRequest request) {
        long startedAt = System.nanoTime();
        String latestUserMessage = request.messages().stream()
                .filter(message -> message.role() == MessageRole.USER)
                .max(Comparator.comparing(Message::createdAt))
                .map(Message::content)
                .orElse("");

        String answer = "Stub assistant reply: I received your message - " + latestUserMessage;
        long latencyMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
        ModelUsage usage = new ModelUsage(
                PROVIDER,
                MODEL,
                estimateTokens(latestUserMessage),
                estimateTokens(answer),
                latencyMs
        );
        return new ChatModelResponse(answer, usage);
    }

    private int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }
}
