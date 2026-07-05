package com.example.agentbackend.workflow.intent;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "agent.support.intent.prompt")
public class SupportIntentPromptProperties {

    private String systemTemplateLocation = "classpath:prompts/support-intent-system.md";
    private String userTemplateLocation = "classpath:prompts/support-intent-user.md";
    private String jsonSchemaLocation = "classpath:prompts/support-intent-schema.json";

    public String getSystemTemplateLocation() {
        return systemTemplateLocation;
    }

    public void setSystemTemplateLocation(String systemTemplateLocation) {
        this.systemTemplateLocation = systemTemplateLocation;
    }

    public String getUserTemplateLocation() {
        return userTemplateLocation;
    }

    public void setUserTemplateLocation(String userTemplateLocation) {
        this.userTemplateLocation = userTemplateLocation;
    }

    public String getJsonSchemaLocation() {
        return jsonSchemaLocation;
    }

    public void setJsonSchemaLocation(String jsonSchemaLocation) {
        this.jsonSchemaLocation = jsonSchemaLocation;
    }
}
