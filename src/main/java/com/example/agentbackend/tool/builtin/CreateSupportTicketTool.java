package com.example.agentbackend.tool.builtin;

import com.example.agentbackend.domain.ToolRiskLevel;
import com.example.agentbackend.tool.AgentTool;
import com.example.agentbackend.tool.ToolExecutionContext;
import jakarta.validation.constraints.NotBlank;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

@Component
public class CreateSupportTicketTool implements AgentTool<CreateSupportTicketTool.Input, CreateSupportTicketTool.Output> {

    @Override
    public String name() {
        return "create_support_ticket";
    }

    @Override
    public String description() {
        return "Create a customer support ticket. This write operation requires human approval.";
    }

    @Override
    public Class<Input> inputType() {
        return Input.class;
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.WRITE_REQUIRES_APPROVAL;
    }

    @Override
    public Set<String> requiredPermissions() {
        return Set.of("ticket:create");
    }

    @Override
    public Output execute(Input input, ToolExecutionContext context) {
        String ticketId = "TICKET-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return new Output(
                ticketId,
                input.orderId(),
                input.title(),
                "OPEN",
                context.userId()
        );
    }

    public record Input(
            @NotBlank String orderId,
            @NotBlank String title,
            @NotBlank String description
    ) {
    }

    public record Output(
            String ticketId,
            String orderId,
            String title,
            String status,
            String createdBy
    ) {
    }
}
