package com.example.agentbackend.workflow.support;

import com.example.agentbackend.workflow.WorkflowContext;
import com.example.agentbackend.workflow.WorkflowNode;
import com.example.agentbackend.workflow.WorkflowNodeResult;

import java.util.List;
import java.util.Map;

public class PolicyKnowledgeBaseNotConfiguredNode implements WorkflowNode {
    @Override
    public String name() {
        return "policy_knowledge_base_config";
    }

    @Override
    public WorkflowNodeResult execute(WorkflowContext context) {
        String answer = "当前租户还没有配置政策知识库，暂时无法基于知识库确认该问题。";
        Map<String, Object> trace = Map.of(
                "workflow", "policy-rag-workflow",
                "status", "SKIPPED",
                "reason", "policy_knowledge_base_not_configured"
        );
        return new WorkflowNodeResult(
                name(),
                "SKIPPED",
                Map.of("query", context.inputString("query")),
                Map.of("answer", answer, "trace", trace, "citations", List.of()),
                Map.of("finalAnswer", answer, "ragWorkflowTrace", trace, "citations", List.of()),
                1
        );
    }
}
