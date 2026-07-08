package com.example.agentbackend.web;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.service.ConversationService;
import com.example.agentbackend.service.SendMessageResult;
import com.example.agentbackend.service.ToolApprovalService;
import com.example.agentbackend.tool.ToolExecutionRequest;
import com.example.agentbackend.workflow.support.SupportAgentOrchestrator;
import com.example.agentbackend.workflow.support.SupportAgentRequest;
import com.example.agentbackend.workflow.support.SupportAgentResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "agent.model.chat.provider=stub",
        "agent.store.conversation=in-memory"
})
@AutoConfigureMockMvc
class AgentRunControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private ToolApprovalService toolApprovalService;

    @Autowired
    private SupportAgentOrchestrator supportAgentOrchestrator;

    @Test
    void returnsCompleteRunReport() throws Exception {
        SupportAgentResult result = supportAgentOrchestrator.run(new SupportAgentRequest(
                "tenant-a",
                "user-1",
                UUID.randomUUID(),
                "Where is my order 10086?",
                Map.of("orderId", "10086"),
                Set.of("order:read")
        ));

        mockMvc.perform(get("/api/agent-runs/{runId}", result.agentRun().id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(result.agentRun().id().toString()))
                .andExpect(jsonPath("$.report.runId").value(result.agentRun().id().toString()))
                .andExpect(jsonPath("$.report.status").value("COMPLETED"))
                .andExpect(jsonPath("$.report.workflow").value("order-status-workflow"))
                .andExpect(jsonPath("$.report.durationMs").isNumber())
                .andExpect(jsonPath("$.report.tokenUsage.totalTokens").isNumber())
                .andExpect(jsonPath("$.report.steps[0].name").value("support_intake"))
                .andExpect(jsonPath("$.report.steps[1].name").value("order_lookup"))
                .andExpect(jsonPath("$.report.tools[0].toolName").value("search_order"))
                .andExpect(jsonPath("$.report.failure").doesNotExist());
    }

    @Test
    void runReportIncludesFailureReason() throws Exception {
        SupportAgentResult result = supportAgentOrchestrator.run(new SupportAgentRequest(
                "tenant-a",
                "user-1",
                UUID.randomUUID(),
                "Where is my order 10086?",
                Map.of("orderId", "10086"),
                Set.of()
        ));

        mockMvc.perform(get("/api/agent-runs/{runId}", result.agentRun().id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("FAILED"))
                .andExpect(jsonPath("$.report.failure.type").value("PERMISSION_DENIED"))
                .andExpect(jsonPath("$.report.failure.message").isString())
                .andExpect(jsonPath("$.report.failure.recoverable").value(false));
    }

    @Test
    void streamsConversationRunEventsAsSse() throws Exception {
        var conversation = conversationService.createConversation("tenant-a", "user-1", "SSE test", null);
        SendMessageResult messageResult = conversationService.sendMessage(
                conversation.id(),
                "Hello from SSE test",
                null
        );

        String body = streamEvents(messageResult.agentRun().id());

        assertThat(body).contains("event:RUN_STARTED");
        assertThat(body).contains("event:MODEL_CALL_STARTED");
        assertThat(body).contains("event:MODEL_CALL_COMPLETED");
        assertThat(body).contains("event:RUN_COMPLETED");
    }

    @Test
    void streamsApprovalRunEventsAsSse() throws Exception {
        AgentRun waitingRun = toolApprovalService.requestApproval(
                "create_support_ticket",
                new ToolExecutionRequest(
                        UUID.randomUUID(),
                        "tenant-a",
                        "user-1",
                        Set.of("ticket:create"),
                        Map.of(
                                "orderId", "10000",
                                "title", "Delivery exception",
                                "description", "Address verification failed"
                        )
                )
        );
        AgentRun completedRun = toolApprovalService.approve(waitingRun.id());

        String body = streamEvents(completedRun.id());

        assertThat(body).contains("event:APPROVAL_REQUIRED");
        assertThat(body).contains("event:APPROVAL_GRANTED");
        assertThat(body).contains("event:TOOL_CALL_STARTED");
        assertThat(body).contains("event:TOOL_CALL_COMPLETED");
        assertThat(body).contains("event:RUN_COMPLETED");
    }

    private String streamEvents(UUID runId) throws Exception {
        MvcResult started = mockMvc.perform(get("/api/agent-runs/{runId}/events", runId))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult completed = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn();

        return completed.getResponse().getContentAsString();
    }
}
