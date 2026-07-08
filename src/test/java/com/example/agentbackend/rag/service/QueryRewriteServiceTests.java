package com.example.agentbackend.rag.service;

import com.example.agentbackend.rag.rewrite.QueryRewriteRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "agent.model.embedding.provider=stub",
        "agent.model.chat.provider=stub"
})
class QueryRewriteServiceTests {

    @Autowired
    private QueryRewriteService queryRewriteService;

    @Test
    void fallsBackToRulesWhenModelRewriteIsNotStructured() {
        var result = queryRewriteService.rewrite(new QueryRewriteRequest(
                null,
                null,
                "tenant-a",
                "shipping tracking",
                List.of("USER: when can I see it?")
        ));

        assertThat(result.originalQuery()).isEqualTo("shipping tracking");
        assertThat(result.rewrittenQuery()).contains("shipment package");
        assertThat(result.strategy()).isEqualTo("model_with_rule_fallback");
        assertThat(result.modelAttempted()).isTrue();
        assertThat(result.reason()).contains("model_response_not_json");
        assertThat(result.expandedTerms()).contains("tracking shipment package");
        assertThat(result.intents()).contains("SHIPPING_TRACKING");
        assertThat(result.matchedRules()).contains("shipping-tracking");
        assertThat(result.rewrittenQueries()).hasSizeGreaterThan(1);
        assertThat(result.rewrittenQueries().get(0)).contains("shipment package");
    }
}
