package com.example.agentbackend.workflow;

import com.example.agentbackend.workflow.support.SupportAgentOrchestrator;
import com.example.agentbackend.workflow.support.SupportAgentRequest;
import com.example.agentbackend.workflow.support.SupportAgentResult;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Service
public class SupportAgentWorkflowService {

    private final SupportAgentOrchestrator supportAgentOrchestrator;

    public SupportAgentWorkflowService(SupportAgentOrchestrator supportAgentOrchestrator) {
        this.supportAgentOrchestrator = supportAgentOrchestrator;
    }

    public SupportAgentWorkflowResult run(
            String tenantId,
            String userId,
            Set<String> permissions,
            String question,
            String orderId
    ) {
        Map<String, Object> slots = new LinkedHashMap<>();
        slots.put("orderId", orderId);
        slots.put("legacyCustomerSupportWorkflow", true);
        SupportAgentResult result = supportAgentOrchestrator.run(new SupportAgentRequest(
                tenantId,
                userId,
                null,
                question,
                slots,
                permissions
        ));
        return new SupportAgentWorkflowResult(result.agentRun(), result.nodes());
    }
}
