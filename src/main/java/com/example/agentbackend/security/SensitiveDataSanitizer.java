package com.example.agentbackend.security;

import org.springframework.stereotype.Component;

import java.lang.reflect.RecordComponent;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class SensitiveDataSanitizer {

    private static final String MASK = "***";
    private static final Set<String> SENSITIVE_KEYWORDS = Set.of(
            "password",
            "secret",
            "token",
            "apiKey",
            "authorization",
            "credential",
            "email",
            "phone"
    );

    public Object sanitize(Object value) {
        return sanitizeValue(null, value);
    }

    private Object sanitizeValue(String key, Object value) {
        if (value == null) {
            return null;
        }
        if (isSensitiveKey(key)) {
            return MASK;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sanitized = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String entryKey = String.valueOf(entry.getKey());
                sanitized.put(entryKey, sanitizeValue(entryKey, entry.getValue()));
            }
            return sanitized;
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream()
                    .map(item -> sanitizeValue(null, item))
                    .toList();
        }
        if (value.getClass().isRecord()) {
            return sanitizeRecord(value);
        }
        return value;
    }

    private Map<String, Object> sanitizeRecord(Object record) {
        Map<String, Object> sanitized = new LinkedHashMap<>();
        for (RecordComponent component : record.getClass().getRecordComponents()) {
            try {
                sanitized.put(component.getName(), sanitizeValue(
                        component.getName(),
                        component.getAccessor().invoke(record)
                ));
            } catch (ReflectiveOperationException exception) {
                sanitized.put(component.getName(), MASK);
            }
        }
        return sanitized;
    }

    private boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.replace("_", "").replace("-", "").toLowerCase();
        return SENSITIVE_KEYWORDS.stream()
                .map(keyword -> keyword.toLowerCase())
                .anyMatch(normalized::contains);
    }
}
