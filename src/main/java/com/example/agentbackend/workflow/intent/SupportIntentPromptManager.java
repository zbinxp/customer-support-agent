package com.example.agentbackend.workflow.intent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class SupportIntentPromptManager {

    private static final List<String> SUPPORTED_INTENTS = List.of(
            "ORDER_STATUS",
            "LOGISTICS_ISSUE",
            "REFUND_RETURN",
            "MODIFY_ORDER",
            "SUPPORT_TICKET",
            "POLICY_QA",
            "HUMAN_HANDOFF",
            "UNKNOWN"
    );

    private final SupportIntentPromptProperties properties;
    private final ResourceLoader resourceLoader;
    private final ObjectMapper objectMapper;

    public SupportIntentPromptManager(
            SupportIntentPromptProperties properties,
            ResourceLoader resourceLoader,
            ObjectMapper objectMapper
    ) {
        this.properties = properties;
        this.resourceLoader = resourceLoader;
        this.objectMapper = objectMapper;
    }

    public SupportIntentPrompt createPrompt(SupportIntentPromptRequest request) {
        String jsonSchema = read(properties.getJsonSchemaLocation());
        Map<String, String> variables = Map.of(
                "tenantId", value(request.tenantId()),
                "userId", value(request.userId()),
                "message", value(request.message()),
                "slots", json(request.slots() == null ? Map.of() : request.slots()),
                "permissions", json(request.permissions() == null ? Set.of() : request.permissions()),
                "recentMessages", json(request.recentMessages() == null ? List.of() : request.recentMessages()),
                "supportedIntents", json(SUPPORTED_INTENTS),
                "jsonSchema", jsonSchema
        );
        return new SupportIntentPrompt(
                render(read(properties.getSystemTemplateLocation()), variables),
                render(read(properties.getUserTemplateLocation()), variables),
                jsonSchema
        );
    }

    private String render(String template, Map<String, String> variables) {
        String rendered = template;
        for (Map.Entry<String, String> entry : variables.entrySet()) {
            rendered = rendered.replace("{{" + entry.getKey() + "}}", entry.getValue());
        }
        return rendered;
    }

    private String read(String location) {
        Resource resource = resourceLoader.getResource(location);
        try (var inputStream = resource.getInputStream()) {
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read support intent prompt resource: " + location, exception);
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Unable to serialize support intent prompt value", exception);
        }
    }

    private String value(String value) {
        return value == null ? "" : value;
    }
}
