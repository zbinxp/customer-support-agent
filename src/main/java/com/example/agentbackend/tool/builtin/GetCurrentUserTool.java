package com.example.agentbackend.tool.builtin;

import com.example.agentbackend.domain.ToolRiskLevel;
import com.example.agentbackend.tool.AgentTool;
import com.example.agentbackend.tool.ToolExecutionContext;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class GetCurrentUserTool implements AgentTool<GetCurrentUserTool.Input, GetCurrentUserTool.Output> {

    @Override
    public String name() {
        return "get_current_user";
    }

    @Override
    public String description() {
        return "Return the current authenticated user profile.";
    }

    @Override
    public Class<Input> inputType() {
        return Input.class;
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.READ_ONLY;
    }

    @Override
    public Set<String> requiredPermissions() {
        return Set.of("user:read:self");
    }

    @Override
    public Output execute(Input input, ToolExecutionContext context) {
        return new Output(
                context.userId(),
                context.tenantId(),
                "Demo User",
                "demo.user@example.com",
                Set.copyOf(context.permissions())
        );
    }

    public record Input() {
    }

    public record Output(
            String userId,
            String tenantId,
            String displayName,
            String email,
            Set<String> permissions
    ) {
    }
}
