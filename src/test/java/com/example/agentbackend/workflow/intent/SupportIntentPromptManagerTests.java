package com.example.agentbackend.workflow.intent;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class SupportIntentPromptManagerTests {

    @Autowired
    private SupportIntentPromptManager promptManager;

    @Test
    void createsPromptFromConfiguredResources() {
        SupportIntentPrompt prompt = promptManager.createPrompt(new SupportIntentPromptRequest(
                "tenant-a",
                "user-1",
                "订单10000派送失败了，也想了解退款规则",
                Map.of("orderId", "10000"),
                Set.of("order:read", "ticket:create"),
                List.of("USER: Where is my package?")
        ));

        assertThat(prompt.systemPrompt())
                .contains("customer support agent")
                .contains("LOGISTICS_ISSUE")
                .contains("REFUND_RETURN")
                .contains("\"primaryIntent\"");
        assertThat(prompt.userPrompt())
                .contains("tenant-a")
                .contains("user-1")
                .contains("10000")
                .contains("ticket:create")
                .doesNotContain("{{message}}");
        assertThat(prompt.jsonSchema())
                .contains("\"intents\"")
                .contains("\"missingSlots\"");
    }
}
