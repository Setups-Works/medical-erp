package com.setupsworks.marunthagam.modules.integrations.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.modules.integrations.api.LlmClient;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AIA-03: Groq's OpenAI-compatible chat completions API with tool calling. The key, model, address, timeout, answer length and
 * retries come from configuration ({@code meno.ai.*}); with no key or model the client reports itself unavailable. Neither the
 * request nor the reply is ever logged.
 */
@Component
@EnableConfigurationProperties(GroqLlmAdapter.Properties.class)
class GroqLlmAdapter implements LlmClient {

    @ConfigurationProperties("meno.ai")
    record Properties(@DefaultValue("https://api.groq.com/openai/v1/chat/completions") String url, @DefaultValue("") String apiKey,
            @DefaultValue("") String model, @DefaultValue("30") int timeoutSeconds, @DefaultValue("800") int maxTokens, @DefaultValue("1") int retries) {
    }

    private final Properties properties;
    private final RestClient http;
    private final JsonMapper json;

    GroqLlmAdapter(Properties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(Math.max(1, properties.timeoutSeconds())));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public boolean available() {
        return !properties.apiKey().isBlank() && !properties.model().isBlank();
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public Reply chat(List<Message> messages, List<Tool> tools) {
        if (!available()) {
            throw new LlmUnavailableException("No provider is configured");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.model());
        body.put("max_tokens", properties.maxTokens());
        body.put("temperature", 0);
        body.put("messages", messages.stream().map(GroqLlmAdapter::wire).toList());
        if (!tools.isEmpty()) {
            body.put("tools", tools.stream().map(t -> Map.of("type", "function", "function",
                    Map.of("name", t.name(), "description", t.description(), "parameters", t.parameters()))).toList());
        }
        int attempts = Math.max(0, properties.retries()) + 1;
        for (int attempt = 1; ; attempt++) {
            try {
                String raw = http.post().uri(properties.url()).header("Authorization", "Bearer " + properties.apiKey())
                        .contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(body)).retrieve().body(String.class);
                return read(raw);
            } catch (RestClientResponseException e) {
                // Only a rate limit or a server fault is worth trying again.
                if (attempt >= attempts || (e.getStatusCode().value() != 429 && !e.getStatusCode().is5xxServerError())) {
                    throw new LlmUnavailableException("Provider answered " + e.getStatusCode().value());
                }
                pause(attempt);
            } catch (RestClientException e) {
                if (attempt >= attempts) {
                    throw new LlmUnavailableException("Provider could not be reached");
                }
                pause(attempt);
            }
        }
    }

    private static void pause(int attempt) {
        try {
            Thread.sleep(250L * attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmUnavailableException("Interrupted");
        }
    }

    private static Map<String, Object> wire(Message m) {
        Map<String, Object> w = new LinkedHashMap<>();
        w.put("role", m.role());
        w.put("content", m.content() == null ? "" : m.content());
        if (m.toolCallId() != null) {
            w.put("tool_call_id", m.toolCallId());
        }
        if (!m.toolCalls().isEmpty()) {
            w.put("tool_calls", m.toolCalls().stream().map(c -> Map.of("id", c.id(), "type", "function", "function", Map.of("name", c.name(), "arguments", c.arguments()))).toList());
        }
        return w;
    }

    private Reply read(String raw) {
        try {
            JsonNode root = json.readTree(raw);
            JsonNode message = root.path("choices").path(0).path("message");
            if (message.isMissingNode()) {
                throw new LlmUnavailableException("Provider reply had no message");
            }
            List<ToolCall> calls = new ArrayList<>();
            for (JsonNode c : message.path("tool_calls")) {
                calls.add(new ToolCall(c.path("id").asText(), c.path("function").path("name").asText(), c.path("function").path("arguments").asText("{}")));
            }
            JsonNode content = message.path("content");
            return new Reply(content.isNull() || content.isMissingNode() ? "" : content.asText(), calls, root.path("usage").path("prompt_tokens").asInt(0), root.path("usage").path("completion_tokens").asInt(0));
        } catch (LlmUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new LlmUnavailableException("Provider reply could not be read");
        }
    }
}
