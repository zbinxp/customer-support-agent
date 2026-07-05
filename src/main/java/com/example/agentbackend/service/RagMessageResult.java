package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.Conversation;
import com.example.agentbackend.domain.Message;

import java.util.List;

public record RagMessageResult(
        Conversation conversation,
        Message userMessage,
        Message assistantMessage,
        AgentRun agentRun,
        List<RagCitation> citations
) {
}
