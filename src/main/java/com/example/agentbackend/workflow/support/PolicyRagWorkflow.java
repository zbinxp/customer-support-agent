package com.example.agentbackend.workflow.support;

import com.example.agentbackend.workflow.RagRetrievalWorkflowNode;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class PolicyRagWorkflow implements SupportWorkflow {

    private final WorkflowEngine workflowEngine;
    private final TenantKnowledgeBaseResolver knowledgeBaseResolver;
    private final RagRetrievalWorkflowNode ragRetrievalWorkflowNode;
    private final RagAnswerGenerationNode ragAnswerGenerationNode;

    public PolicyRagWorkflow(
            WorkflowEngine workflowEngine,
            TenantKnowledgeBaseResolver knowledgeBaseResolver,
            RagRetrievalWorkflowNode ragRetrievalWorkflowNode,
            RagAnswerGenerationNode ragAnswerGenerationNode
    ) {
        this.workflowEngine = workflowEngine;
        this.knowledgeBaseResolver = knowledgeBaseResolver;
        this.ragRetrievalWorkflowNode = ragRetrievalWorkflowNode;
        this.ragAnswerGenerationNode = ragAnswerGenerationNode;
    }

    @Override
    public String name() {
        return "policy-rag-workflow";
    }

    @Override
    public boolean supports(SupportIntent intent) {
        return intent.type() == SupportIntentType.POLICY_QA;
    }

    @Override
    public WorkflowExecutionResult execute(SupportAgentContext context, SupportIntent intent) {
        Map<String, Object> slots = new LinkedHashMap<>(context.slots());
        slots.putAll(intent.extractedSlots());
        UUID knowledgeBaseId = knowledgeBaseResolver.resolvePolicyKnowledgeBaseId(context.tenantId(), slots)
                .orElse(null);
        if (knowledgeBaseId == null) {
            return workflowEngine.execute(name(), context.withSlots(slots), List.of(new PolicyKnowledgeBaseNotConfiguredNode()));
        }
        slots.put("knowledgeBaseId", knowledgeBaseId.toString());
        slots.putIfAbsent("query", context.message());
        slots.putIfAbsent("topK", 3);
        return workflowEngine.execute(name(), context.withSlots(slots), List.of(
                ragRetrievalWorkflowNode,
                ragAnswerGenerationNode
        ));
    }
}
