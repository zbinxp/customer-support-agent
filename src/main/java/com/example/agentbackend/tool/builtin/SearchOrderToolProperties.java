package com.example.agentbackend.tool.builtin;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "agent.tools.search-order")
public class SearchOrderToolProperties {

    private long timeoutMs = 3_000;

    public long getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(long timeoutMs) {
        this.timeoutMs = timeoutMs <= 0 ? 3_000 : timeoutMs;
    }
}
