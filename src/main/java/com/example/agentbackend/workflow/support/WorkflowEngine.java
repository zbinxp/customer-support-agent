package com.example.agentbackend.workflow.support;

import com.example.agentbackend.workflow.WorkflowContext;
import com.example.agentbackend.workflow.WorkflowNode;
import com.example.agentbackend.workflow.WorkflowNodeResult;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class WorkflowEngine {

    public WorkflowExecutionResult execute(
            String workflowName,
            SupportAgentContext context,
            List<WorkflowNode> nodes
    ) {
        WorkflowContext nodeContext = new WorkflowContext(
                context.runId(),
                context.tenantId(),
                context.userId(),
                context.permissions(),
                inputFrom(context),
                context.facts()
        );
        List<WorkflowNodeResult> results = new ArrayList<>();
        for (WorkflowNode node : nodes) {
            WorkflowNodeResult result = node.execute(nodeContext);
            results.add(result);
            nodeContext = nodeContext.withFacts(result.facts());
        }
        SupportAgentContext updated = context.withFacts(nodeContext.facts());
        String finalAnswer = updated.facts().getOrDefault("finalAnswer", "").toString();
        return new WorkflowExecutionResult(
                workflowName,
                updated,
                results,
                finalAnswer,
                Map.of("nodeCount", results.size())
        );
    }

    private Map<String, Object> inputFrom(SupportAgentContext context) {
        Map<String, Object> input = new LinkedHashMap<>(context.slots());
        input.putIfAbsent("question", context.message());
        input.putIfAbsent("query", context.message());
        return Map.copyOf(input);
    }
}
