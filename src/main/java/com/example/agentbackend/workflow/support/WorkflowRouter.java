package com.example.agentbackend.workflow.support;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class WorkflowRouter {

    private final List<SupportWorkflow> workflows;

    public WorkflowRouter(List<SupportWorkflow> workflows) {
        this.workflows = workflows;
    }

    public SupportWorkflow route(SupportIntent intent) {
        return workflows.stream()
                .filter(workflow -> workflow.supports(intent))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No support workflow for intent: " + intent.type()));
    }
}
