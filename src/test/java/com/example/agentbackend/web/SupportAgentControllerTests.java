package com.example.agentbackend.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SupportAgentControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void acceptsNaturalLanguageMessageThroughUnifiedEndpoint() throws Exception {
        mockMvc.perform(post("/api/support-agent/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "tenant-a",
                                  "userId": "user-1",
                                  "message": "Where is my order 10086?",
                                  "slots": {"orderId": "10086"},
                                  "permissions": ["order:read"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.intent").value("ORDER_STATUS"))
                .andExpect(jsonPath("$.workflow").value("order-status-workflow"))
                .andExpect(jsonPath("$.finalAnswer", containsString("订单 10086")));
    }
}
