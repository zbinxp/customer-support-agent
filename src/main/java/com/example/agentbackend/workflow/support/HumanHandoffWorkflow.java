package com.example.agentbackend.workflow.support;

import com.example.agentbackend.workflow.WorkflowContext;
import com.example.agentbackend.workflow.WorkflowNode;
import com.example.agentbackend.workflow.WorkflowNodeResult;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class HumanHandoffWorkflow implements SupportWorkflow {

    private final WorkflowEngine workflowEngine;

    public HumanHandoffWorkflow(WorkflowEngine workflowEngine) {
        this.workflowEngine = workflowEngine;
    }

    @Override
    public String name() {
        return "human-handoff-workflow";
    }

    @Override
    public boolean supports(SupportIntent intent) {
        return intent.type() == SupportIntentType.HUMAN_HANDOFF || intent.type() == SupportIntentType.UNKNOWN;
    }

    @Override
    public WorkflowExecutionResult execute(SupportAgentContext context, SupportIntent intent) {
        return workflowEngine.execute(name(), context.withSlots(intent.extractedSlots()), List.of(new HandoffNode()));
    }

    private static class HandoffNode implements WorkflowNode {
        @Override
        public String name() {
            return "handoff_reason_analysis";
        }

        @Override
        public WorkflowNodeResult execute(WorkflowContext context) {
            String answer = "我需要更多信息才能继续处理。请补充订单号、问题类型或希望我执行的动作。";
            return new WorkflowNodeResult(
                    name(),
                    "CLARIFICATION_REQUIRED",
                    Map.of("question", context.inputString("question")),
                    Map.of("answer", answer),
                    Map.of("finalAnswer", answer),
                    1
            );
        }
    }
}
