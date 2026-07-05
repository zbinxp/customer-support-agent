package com.example.agentbackend.rag.rewrite;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "agent.rag.rewrite")
public class RagRewriteProperties {

    private int maxQueries = 3;
    private List<RewriteRule> rules = new ArrayList<>(List.of(
            new RewriteRule(
                    "shipping-tracking",
                    "SHIPPING_TRACKING",
                    List.of("tracking", "物流", "物流单号", "包裹"),
                    List.of("tracking shipment package", "shipment tracking availability"),
                    List.of(),
                    List.of()
            ),
            new RewriteRule(
                    "refund-payment",
                    "REFUND_PAYMENT",
                    List.of("refund", "退款", "退货", "多久到账"),
                    List.of("refund return payment", "original payment method refund timeline"),
                    List.of(),
                    List.of()
            ),
            new RewriteRule(
                    "shipping-delay",
                    "SHIPPING_DELAY",
                    List.of("delay", "delayed", "延迟", "没收到"),
                    List.of("delay delayed exception", "weather address verification delay"),
                    List.of(),
                    List.of()
            )
    ));

    public int getMaxQueries() {
        return maxQueries;
    }

    public void setMaxQueries(int maxQueries) {
        this.maxQueries = maxQueries;
    }

    public List<RewriteRule> getRules() {
        return rules;
    }

    public void setRules(List<RewriteRule> rules) {
        this.rules = rules;
    }

    public static class RewriteRule {
        private String id;
        private String intent;
        private List<String> triggers = new ArrayList<>();
        private List<String> expansions = new ArrayList<>();
        private List<String> tenantIds = new ArrayList<>();
        private List<String> knowledgeBaseIds = new ArrayList<>();

        public RewriteRule() {
        }

        public RewriteRule(
                String id,
                String intent,
                List<String> triggers,
                List<String> expansions,
                List<String> tenantIds,
                List<String> knowledgeBaseIds
        ) {
            this.id = id;
            this.intent = intent;
            this.triggers = new ArrayList<>(triggers);
            this.expansions = new ArrayList<>(expansions);
            this.tenantIds = new ArrayList<>(tenantIds);
            this.knowledgeBaseIds = new ArrayList<>(knowledgeBaseIds);
        }

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getIntent() {
            return intent;
        }

        public void setIntent(String intent) {
            this.intent = intent;
        }

        public List<String> getTriggers() {
            return triggers;
        }

        public void setTriggers(List<String> triggers) {
            this.triggers = triggers;
        }

        public List<String> getExpansions() {
            return expansions;
        }

        public void setExpansions(List<String> expansions) {
            this.expansions = expansions;
        }

        public List<String> getTenantIds() {
            return tenantIds;
        }

        public void setTenantIds(List<String> tenantIds) {
            this.tenantIds = tenantIds;
        }

        public List<String> getKnowledgeBaseIds() {
            return knowledgeBaseIds;
        }

        public void setKnowledgeBaseIds(List<String> knowledgeBaseIds) {
            this.knowledgeBaseIds = knowledgeBaseIds;
        }
    }
}
