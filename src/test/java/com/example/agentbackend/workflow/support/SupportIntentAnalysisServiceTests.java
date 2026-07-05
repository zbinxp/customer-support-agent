package com.example.agentbackend.workflow.support;

import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.model.ChatModelResponse;
import com.example.agentbackend.model.ModelClient;
import com.example.agentbackend.workflow.intent.SupportIntentPrompt;
import com.example.agentbackend.workflow.intent.SupportIntentPromptManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SupportIntentAnalysisServiceTests {

    @Test
    void retriesOnceWhenStructuredIntentOutputCannotBeParsed() {
        SupportIntentPromptManager promptManager = mock(SupportIntentPromptManager.class);
        when(promptManager.createPrompt(any())).thenReturn(new SupportIntentPrompt("system", "user", "{}"));
        AtomicInteger calls = new AtomicInteger();
        ModelClient modelClient = request -> {
            int attempt = calls.incrementAndGet();
            if (attempt == 1) {
                return response("not-json");
            }
            return response("""
                    {
                      "intents": [
                        {
                          "type": "ORDER_STATUS",
                          "confidence": 0.91,
                          "extractedSlots": {"orderId": "10086"},
                          "reason": "retry produced valid json"
                        }
                      ]
                    }
                    """);
        };
        SupportIntentAnalysisService service = new SupportIntentAnalysisService(
                promptManager,
                modelClient,
                new ObjectMapper()
        );

        var result = service.analyze(new SupportAgentRequest(
                "tenant-a",
                "user-1",
                UUID.randomUUID(),
                "Where is my order 10086?",
                Map.of(),
                Set.of("order:read")
        ));

        assertThat(calls.get()).isEqualTo(2);
        assertThat(result.intents()).extracting(SupportIntent::type)
                .containsExactly(SupportIntentType.ORDER_STATUS);
        assertThat(result.trace())
                .containsEntry("retryUsed", true)
                .containsEntry("fallbackUsed", false)
                .containsEntry("modelAttempts", 2);
    }

    private ChatModelResponse response(String content) {
        return new ChatModelResponse(
                content,
                new ModelUsage("test", "test-model", 1, 1, 1)
        );
    }
}
