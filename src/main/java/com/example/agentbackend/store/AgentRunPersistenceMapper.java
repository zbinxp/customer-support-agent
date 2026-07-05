package com.example.agentbackend.store;

import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.domain.RunEvent;
import com.example.agentbackend.domain.ToolCall;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class AgentRunPersistenceMapper {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };
    private static final TypeReference<List<ToolCall>> TOOL_CALLS_TYPE = new TypeReference<>() {
    };
    private static final TypeReference<List<RunEvent>> EVENTS_TYPE = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;

    public AgentRunPersistenceMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to serialize agent run state", exception);
        }
    }

    public Map<String, Object> contextFromJson(String json) {
        if (json == null || json.isBlank()) {
            json = "{}";
        }
        return read(json, MAP_TYPE);
    }

    public List<ToolCall> toolCallsFromJson(String json) {
        if (json == null || json.isBlank()) {
            json = "[]";
        }
        return read(json, TOOL_CALLS_TYPE);
    }

    public List<RunEvent> eventsFromJson(String json) {
        if (json == null || json.isBlank()) {
            json = "[]";
        }
        return read(json, EVENTS_TYPE);
    }

    public ModelUsage usageFromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, ModelUsage.class);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to deserialize model usage", exception);
        }
    }

    private <T> T read(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to deserialize agent run state", exception);
        }
    }
}
