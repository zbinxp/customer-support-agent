package com.example.agentbackend.model;

import com.example.agentbackend.domain.Message;

import java.util.List;

public record ChatModelRequest(
        String conversationId,
        List<Message> messages
) {
}
