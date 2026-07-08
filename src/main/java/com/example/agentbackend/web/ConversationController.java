package com.example.agentbackend.web;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.Conversation;
import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.ModelUsage;
import com.example.agentbackend.rag.service.KnowledgeBaseNotFoundException;
import com.example.agentbackend.domain.Conversation;
import com.example.agentbackend.service.ConversationNotFoundException;
import com.example.agentbackend.service.ConversationService;
import com.example.agentbackend.service.ConversationSummary;
import com.example.agentbackend.service.RagCitation;
import com.example.agentbackend.service.RagMessageResult;
import com.example.agentbackend.service.SendMessageResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateConversationResponse createConversation(@Valid @RequestBody CreateConversationRequest request) {
        Conversation conversation = conversationService.createConversation(
                request.tenantId(),
                request.userId(),
                request.title(),
                request.modelProviderId()
        );
        return CreateConversationResponse.from(conversation);
    }

    @GetMapping
    public List<ConversationSummary> listConversations(@RequestParam String tenantId) {
        return conversationService.listByTenantId(tenantId);
    }

    @GetMapping("/{conversationId}")
    public Conversation getConversation(@PathVariable UUID conversationId) {
        return conversationService.getConversation(conversationId);
    }

    @DeleteMapping("/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteConversation(@PathVariable UUID conversationId) {
        conversationService.deleteConversation(conversationId);
    }

    @PostMapping("/{conversationId}/messages")
    public SendMessageResponse sendMessage(
            @PathVariable UUID conversationId,
            @Valid @RequestBody SendMessageRequest request
    ) {
        SendMessageResult result = conversationService.sendMessage(conversationId, request.content(), request.modelProviderId());
        return SendMessageResponse.from(result);
    }

    @PostMapping("/{conversationId}/rag-messages")
    public RagMessageResponse sendRagMessage(
            @PathVariable UUID conversationId,
            @Valid @RequestBody SendRagMessageRequest request
    ) {
        RagMessageResult result = conversationService.sendRagMessage(
                conversationId,
                request.knowledgeBaseId(),
                request.content(),
                request.topK(),
                request.modelProviderId()
        );
        return RagMessageResponse.from(result);
    }

    @ExceptionHandler(ConversationNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse handleNotFound(ConversationNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(KnowledgeBaseNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse handleKnowledgeBaseNotFound(KnowledgeBaseNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleBadRequest(IllegalArgumentException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    public record CreateConversationRequest(
            @NotBlank String tenantId,
            @NotBlank String userId,
            @NotBlank String title,
            UUID modelProviderId
    ) {
    }

    public record CreateConversationResponse(
            UUID id,
            String tenantId,
            String userId,
            String title,
            Instant createdAt
    ) {
        static CreateConversationResponse from(Conversation conversation) {
            return new CreateConversationResponse(
                    conversation.id(),
                    conversation.tenantId(),
                    conversation.userId(),
                    conversation.title(),
                    conversation.createdAt()
            );
        }
    }

    public record SendMessageRequest(
            @NotBlank String content,
            UUID modelProviderId
    ) {
    }

    public record SendRagMessageRequest(
            @NotNull UUID knowledgeBaseId,
            @NotBlank String content,
            Integer topK,
            UUID modelProviderId
    ) {
        public SendRagMessageRequest {
            topK = topK == null ? 5 : topK;
        }
    }

    public record SendMessageResponse(
            UUID conversationId,
            Message userMessage,
            Message assistantMessage,
            AgentRunSummary agentRun
    ) {
        static SendMessageResponse from(SendMessageResult result) {
            return new SendMessageResponse(
                    result.conversation().id(),
                    result.userMessage(),
                    result.assistantMessage(),
                    AgentRunSummary.from(result.agentRun())
            );
        }
    }

    public record RagMessageResponse(
            UUID conversationId,
            Message userMessage,
            Message assistantMessage,
            AgentRunSummary agentRun,
            List<RagCitation> citations
    ) {
        static RagMessageResponse from(RagMessageResult result) {
            return new RagMessageResponse(
                    result.conversation().id(),
                    result.userMessage(),
                    result.assistantMessage(),
                    AgentRunSummary.from(result.agentRun()),
                    result.citations()
            );
        }
    }

    public record AgentRunSummary(
            UUID id,
            String status,
            String finalAnswer,
            ModelUsage usage,
            Instant createdAt,
            Instant completedAt
    ) {
        static AgentRunSummary from(AgentRun run) {
            return new AgentRunSummary(
                    run.id(),
                    run.status().name(),
                    run.finalAnswer(),
                    run.usage(),
                    run.createdAt(),
                    run.completedAt()
            );
        }
    }

    public record ErrorResponse(String message) {
    }
}
