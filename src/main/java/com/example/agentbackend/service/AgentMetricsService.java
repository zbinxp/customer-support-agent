package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRunStatus;
import com.example.agentbackend.domain.ToolRiskLevel;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class AgentMetricsService {

    private final MeterRegistry meterRegistry;

    public AgentMetricsService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordAgentRun(AgentRunStatus status, Duration duration) {
        Counter.builder("agent_run_total")
                .description("Total number of agent runs")
                .tag("status", status.name())
                .register(meterRegistry)
                .increment();

        Timer.builder("agent_run_latency_seconds")
                .description("Agent run latency")
                .tag("status", status.name())
                .register(meterRegistry)
                .record(duration);
    }

    public void recordToolCall(String toolName, ToolRiskLevel riskLevel, String status, Duration duration) {
        Counter.builder("agent_tool_call_total")
                .description("Total number of tool calls")
                .tag("tool", toolName)
                .tag("risk", riskLevel.name())
                .tag("status", status)
                .register(meterRegistry)
                .increment();

        Timer.builder("agent_tool_call_latency_seconds")
                .description("Tool call latency")
                .tag("tool", toolName)
                .tag("risk", riskLevel.name())
                .tag("status", status)
                .register(meterRegistry)
                .record(duration);
    }
}
