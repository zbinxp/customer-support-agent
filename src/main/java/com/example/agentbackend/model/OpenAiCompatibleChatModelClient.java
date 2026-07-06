package com.example.agentbackend.model;

import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.ModelUsage;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

@Component
@ConditionalOnExpression(
        "'${agent.model.chat.provider:deepseek}'.equals('deepseek') " +
        "|| '${agent.model.chat.provider}'.equals('openai-compatible') " +
        "|| '${agent.model.chat.provider}'.equals('ollama')"
)
public class OpenAiCompatibleChatModelClient implements ModelClient {

    private static final List<String> API_KEY_REQUIRED = List.of("deepseek", "openai");

    private final ChatModelProperties properties;
    private final RestClient restClient;

    public OpenAiCompatibleChatModelClient(ChatModelProperties properties) {
        this.properties = properties;
        var builder = RestClient.builder()
                .baseUrl(trimTrailingSlash(properties.getBaseUrl()))
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(requestFactory());
        if (properties.getApiKey() != null && !properties.getApiKey().isBlank()) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey());
        }
        this.restClient = builder.build();
    }

    @Override
    public ChatModelResponse chat(ChatModelRequest request) {
        if (API_KEY_REQUIRED.contains(properties.getProvider())
                && (properties.getApiKey() == null || properties.getApiKey().isBlank())) {
            throw new IllegalStateException(
                    "API key is required for provider=" + properties.getProvider());
        }

        long startedAt = System.nanoTime();
        OpenAiChatResponse response = restClient.post()
                .uri("/chat/completions")
                .body(new OpenAiChatRequest(
                        properties.getModel(),
                        toMessages(request.messages()),
                        properties.getTemperature(),
                        properties.getMaxTokens()
                ))
                .retrieve()
                .body(OpenAiChatResponse.class);

        if (response == null || response.choices() == null || response.choices().isEmpty()) {
            throw new IllegalStateException("Chat completion API returned no choices");
        }

        String content = response.choices().get(0).message().content();
        long latencyMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
        OpenAiUsage usage = response.usage();
        return new ChatModelResponse(
                content == null ? "" : content,
                new ModelUsage(
                        properties.getProvider(),
                        properties.getModel(),
                        usage == null ? estimateTokens(request.messages()) : usage.promptTokens(),
                        usage == null ? estimateTokens(content) : usage.completionTokens(),
                        latencyMs
                )
        );
    }

    private List<OpenAiChatMessage> toMessages(List<Message> messages) {
        return messages.stream()
                .map(message -> new OpenAiChatMessage(
                        message.role().name().toLowerCase(Locale.ROOT),
                        message.content()
                ))
                .toList();
    }

    private org.springframework.http.client.ClientHttpRequestFactory requestFactory() {
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(properties.getTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(properties.getTimeoutMs()));
        if (properties.getProxyUrl() != null && !properties.getProxyUrl().isBlank()) {
            URI proxyUri = URI.create(properties.getProxyUrl());
            int port = proxyUri.getPort() == -1 ? 80 : proxyUri.getPort();
            factory.setProxy(new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxyUri.getHost(), port)));
        }
        return factory;
    }

    private String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "https://api.deepseek.com";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private int estimateTokens(List<Message> messages) {
        return messages.stream()
                .map(Message::content)
                .mapToInt(this::estimateTokens)
                .sum();
    }

    private int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }

    private record OpenAiChatRequest(
            String model,
            List<OpenAiChatMessage> messages,
            double temperature,
            @JsonProperty("max_tokens") int maxTokens
    ) {
    }

    private record OpenAiChatMessage(
            String role,
            String content
    ) {
    }

    private record OpenAiChatResponse(
            List<OpenAiChoice> choices,
            OpenAiUsage usage
    ) {
    }

    private record OpenAiChoice(
            OpenAiChatMessage message
    ) {
    }

    private record OpenAiUsage(
            @JsonProperty("prompt_tokens") int promptTokens,
            @JsonProperty("completion_tokens") int completionTokens
    ) {
    }
}
