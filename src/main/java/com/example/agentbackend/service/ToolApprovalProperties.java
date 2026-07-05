package com.example.agentbackend.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@ConfigurationProperties(prefix = "agent.approval")
public class ToolApprovalProperties {

    private Duration timeout = Duration.ofHours(24);

    public Duration getTimeout() {
        return timeout;
    }

    public void setTimeout(Duration timeout) {
        this.timeout = timeout == null ? Duration.ofHours(24) : timeout;
    }
}
