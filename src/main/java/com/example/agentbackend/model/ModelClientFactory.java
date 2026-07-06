package com.example.agentbackend.model;

import com.example.agentbackend.domain.Message;
import com.example.agentbackend.domain.MessageRole;
import com.example.agentbackend.domain.ModelUsage;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@Component
public class ModelClientFactory {

    public ModelClient createClient(ModelProvider provider) {
        return new DynamicModelClient(provider);
    }

    static class DynamicModelClient implements ModelClient {
        private final ModelProvider provider;
        private final RestClient restClient;

        DynamicModelClient(ModelProvider provider) {
            this.provider = provider;
            var builder = RestClient.builder()
                .baseUrl(trimSlash(provider.baseUrl()))
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
            if (provider.apiKey() != null && !provider.apiKey().isBlank()) {
                builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + provider.apiKey());
            }
            var factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofMillis(provider.timeoutMs()));
            factory.setReadTimeout(Duration.ofMillis(provider.timeoutMs()));
            this.restClient = builder.requestFactory(factory).build();
        }

        @Override
        public ChatModelResponse chat(ChatModelRequest request) {
            long startedAt = System.nanoTime();
            var response = restClient.post()
                .uri("/chat/completions")
                .body(new OpenAIRequest(provider.modelName(), toMessages(request.messages()),
                    provider.temperature(), provider.maxTokens()))
                .retrieve()
                .body(OpenAIResponse.class);

            if (response == null || response.choices == null || response.choices.isEmpty()) {
                throw new IllegalStateException("Chat API returned no choices");
            }

            String content = response.choices.get(0).message.content();
            long latencyMs = Math.max(1, (System.nanoTime() - startedAt) / 1_000_000);
            int inTokens = response.usage != null ? response.usage.promptTokens : estimateTokens(request.messages());
            int outTokens = response.usage != null ? response.usage.completionTokens : estimateTokens(content);

            return new ChatModelResponse(content, new ModelUsage(
                provider.providerType(), provider.modelName(), inTokens, outTokens, latencyMs));
        }

        private List<OpenAIMessage> toMessages(List<Message> messages) {
            return messages.stream()
                .map(m -> new OpenAIMessage(m.role().name().toLowerCase(), m.content()))
                .toList();
        }

        private int estimateTokens(List<Message> messages) {
            return messages.stream().mapToInt(m -> m.content() == null ? 0 : Math.max(1, (int) Math.ceil(m.content().length() / 4.0))).sum();
        }

        private int estimateTokens(String text) {
            return text == null ? 0 : Math.max(1, (int) Math.ceil(text.length() / 4.0));
        }

        private String trimSlash(String url) {
            return url == null ? "http://localhost:11434/v1" : (url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
        }

        private record OpenAIRequest(String model, List<OpenAIMessage> messages, double temperature,
            @JsonProperty("max_tokens") int maxTokens) {}
        private record OpenAIMessage(String role, String content) {}
        private record OpenAIResponse(List<OpenAIChoice> choices, OpenAIUsage usage) {}
        private record OpenAIChoice(OpenAIMessage message) {}
        private record OpenAIUsage(@JsonProperty("prompt_tokens") int promptTokens,
            @JsonProperty("completion_tokens") int completionTokens) {}
    }
}
