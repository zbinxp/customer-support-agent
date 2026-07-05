package com.example.agentbackend.workflow.support;

import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.MessageRole;
import com.example.agentbackend.model.ChatModelRequest;
import com.example.agentbackend.model.ChatModelResponse;
import com.example.agentbackend.model.ModelClient;
import com.example.agentbackend.workflow.intent.SupportIntentPrompt;
import com.example.agentbackend.workflow.intent.SupportIntentPromptManager;
import com.example.agentbackend.workflow.intent.SupportIntentPromptRequest;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class SupportIntentAnalysisService {

    private static final double CLARIFY_THRESHOLD = 0.55;

    private final SupportIntentPromptManager promptManager;
    private final ModelClient modelClient;
    private final ObjectMapper objectMapper;

    public SupportIntentAnalysisService(
            SupportIntentPromptManager promptManager,
            ModelClient modelClient,
            ObjectMapper objectMapper
    ) {
        this.promptManager = promptManager;
        this.modelClient = modelClient;
        this.objectMapper = objectMapper;
    }

    public IntentAnalysisResult analyze(SupportAgentRequest request) {
        SupportIntentPrompt prompt = promptManager.createPrompt(new SupportIntentPromptRequest(
                request.tenantId(),
                request.userId(),
                request.message(),
                request.slots(),
                request.permissions(),
                List.of()
        ));

        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("strategy", "llm_with_rule_fallback");
        trace.put("systemPrompt", prompt.systemPrompt());
        trace.put("userPrompt", prompt.userPrompt());
        trace.put("jsonSchema", prompt.jsonSchema());

        ChatModelRequest modelRequest = new ChatModelRequest(
                request.conversationId() == null ? null : request.conversationId().toString(),
                List.of(
                        new Message(UUID.randomUUID(), request.conversationId(), MessageRole.SYSTEM, prompt.systemPrompt(), Map.of(), Instant.now()),
                        new Message(UUID.randomUUID(), request.conversationId(), MessageRole.USER, prompt.userPrompt(), Map.of(), Instant.now())
                )
        );

        List<String> modelResponses = new ArrayList<>();
        List<SupportIntent> intents = List.of();
        ChatModelResponse response = null;
        RuntimeException modelError = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                response = modelClient.chat(modelRequest);
                modelResponses.add(response.content());
                intents = parseModelIntents(response.content());
                if (!intents.isEmpty()) {
                    break;
                }
            } catch (RuntimeException exception) {
                modelError = exception;
                break;
            }
        }
        trace.put("modelAttempts", modelResponses.size() + (modelError == null ? 0 : 1));
        trace.put("modelResponses", modelResponses);
        trace.put("modelResponse", modelResponses.isEmpty() ? "" : modelResponses.get(modelResponses.size() - 1));
        if (response != null) {
            trace.put("modelUsage", response.usage());
        }
        if (modelError != null) {
            trace.put("modelError", modelError.getMessage());
        }

        if (intents.isEmpty()) {
            intents = ruleFallback(request.message(), request.slots());
            trace.put("fallbackUsed", true);
            trace.put("retryUsed", modelResponses.size() > 1);
        } else {
            trace.put("fallbackUsed", false);
            trace.put("retryUsed", modelResponses.size() > 1);
        }
        trace.put("parsedIntents", intents);

        return new IntentAnalysisResult(intents, trace, needsClarification(intents));
    }

    private List<SupportIntent> parseModelIntents(String content) {
        try {
            Map<String, Object> payload = objectMapper.readValue(extractJson(content), new TypeReference<>() {
            });
            Object intentsValue = payload.get("intents");
            if (intentsValue instanceof List<?> list) {
                List<SupportIntent> parsed = new ArrayList<>();
                for (Object item : list) {
                    if (item instanceof Map<?, ?> map) {
                        parsed.add(intentFromMap(map));
                    }
                }
                return parsed;
            }
            if (payload.containsKey("type") || payload.containsKey("intent")) {
                return List.of(intentFromMap(payload));
            }
        } catch (Exception ignored) {
            return List.of();
        }
        return List.of();
    }

    private SupportIntent intentFromMap(Map<?, ?> map) {
        String typeValue = value(map, "type", value(map, "intent", "UNKNOWN"));
        double confidence = doubleValue(map.get("confidence"), 0.5);
        @SuppressWarnings("unchecked")
        Map<String, Object> slots = map.get("extractedSlots") instanceof Map<?, ?> extracted
                ? (Map<String, Object>) extracted
                : map.get("slots") instanceof Map<?, ?> rawSlots
                ? (Map<String, Object>) rawSlots
                : Map.of();
        return new SupportIntent(
                parseIntentType(typeValue),
                confidence,
                slots,
                value(map, "reason", "llm_intent_analysis")
        );
    }

    private String extractJson(String content) {
        if (content == null) {
            return "{}";
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return content.substring(start, end + 1);
        }
        return content;
    }

    private List<SupportIntent> ruleFallback(String message, Map<String, Object> slots) {
        String text = message == null ? "" : message.toLowerCase(Locale.ROOT);
        Map<String, Object> extractedSlots = new LinkedHashMap<>(slots == null ? Map.of() : slots);
        String orderId = extractOrderId(message);
        if (!orderId.isBlank() && !extractedSlots.containsKey("orderId")) {
            extractedSlots.put("orderId", orderId);
        }

        List<SupportIntent> intents = new ArrayList<>();
        if (containsAny(text, "delivery failed", "delayed", "物流", "派送失败", "没收到", "延迟")) {
            intents.add(new SupportIntent(SupportIntentType.LOGISTICS_ISSUE, 0.86, extractedSlots, "rule_logistics_keywords"));
        }
        if (containsAny(text, "refund", "return", "退款", "退货")) {
            intents.add(new SupportIntent(SupportIntentType.REFUND_RETURN, 0.84, extractedSlots, "rule_refund_keywords"));
        }
        if (containsAny(text, "policy", "warranty", "保修", "政策", "规则", "多久", "退货规则")) {
            intents.add(new SupportIntent(SupportIntentType.POLICY_QA, 0.82, extractedSlots, "rule_policy_keywords"));
        }
        if (containsAny(text, "human", "agent", "人工", "客服")) {
            intents.add(new SupportIntent(SupportIntentType.HUMAN_HANDOFF, 0.78, extractedSlots, "rule_handoff_keywords"));
        }
        if ((text.contains("order") || text.contains("订单") || extractedSlots.containsKey("orderId"))
                && intents.stream().noneMatch(intent -> intent.type() == SupportIntentType.LOGISTICS_ISSUE)) {
            intents.add(new SupportIntent(SupportIntentType.ORDER_STATUS, 0.82, extractedSlots, "rule_order_keywords"));
        }
        if (intents.isEmpty() && (text.contains("order") || text.contains("订单") || extractedSlots.containsKey("orderId"))) {
            intents.add(new SupportIntent(SupportIntentType.ORDER_STATUS, 0.82, extractedSlots, "rule_order_keywords"));
        }
        if (intents.isEmpty()) {
            intents.add(new SupportIntent(SupportIntentType.UNKNOWN, 0.35, extractedSlots, "rule_no_clear_intent"));
        }
        return intents.stream().distinct().toList();
    }

    private boolean needsClarification(List<SupportIntent> intents) {
        return intents.isEmpty()
                || intents.stream().allMatch(intent -> intent.type() == SupportIntentType.UNKNOWN || intent.confidence() < CLARIFY_THRESHOLD);
    }

    private boolean containsAny(String text, String... terms) {
        for (String term : terms) {
            if (text.contains(term.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private String extractOrderId(String message) {
        if (message == null) {
            return "";
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\b\\d{4,}\\b").matcher(message);
        return matcher.find() ? matcher.group() : "";
    }

    private SupportIntentType parseIntentType(String value) {
        try {
            return SupportIntentType.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (RuntimeException exception) {
            return SupportIntentType.UNKNOWN;
        }
    }

    private double doubleValue(Object value, double defaultValue) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return value == null ? defaultValue : Double.parseDouble(value.toString());
        } catch (NumberFormatException exception) {
            return defaultValue;
        }
    }

    private String value(Map<?, ?> map, String key, String defaultValue) {
        Object value = map.get(key);
        return value == null ? defaultValue : value.toString();
    }

    public record IntentAnalysisResult(
            List<SupportIntent> intents,
            Map<String, Object> trace,
            boolean needsClarification
    ) {
    }
}
