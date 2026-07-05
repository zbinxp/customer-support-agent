package com.example.agentbackend.workflow.intent;

public record SupportIntentPrompt(
        String systemPrompt,
        String userPrompt,
        String jsonSchema
) {
}
