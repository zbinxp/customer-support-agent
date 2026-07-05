package com.example.agentbackend.service;

import com.example.agentbackend.domain.AgentRun;
import com.example.agentbackend.domain.Conversation;
import com.example.agentbackend.domain.Message;

public record SendMessageResult(
        Conversation conversation,
        Message userMessage,
        Message assistantMessage,
        AgentRun agentRun
) {
}
