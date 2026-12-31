package com.setupsworks.marunthagam.modules.integrations.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.modules.integrations.api.EmbeddingClient;
import com.setupsworks.marunthagam.modules.integrations.api.LlmClient.LlmUnavailableException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The OpenAI-compatible embeddings endpoint ({@code meno.ai.embedding.*}); any provider with that shape works. Never logs the text. */
@Component
class OpenAiEmbeddingAdapter implements EmbeddingClient {

    private final JsonMapper json;
    private final String url;
    private final String apiKey;
    private final String model;
    private final Duration timeout;
    private final int batch;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    OpenAiEmbeddingAdapter(JsonMapper json, @Value("${meno.ai.embedding.url:}") String url, @Value("${meno.ai.embedding.api-key:}") String apiKey,
            @Value("${meno.ai.embedding.model:}") String model, @Value("${meno.ai.timeout-seconds:20}") int timeoutSeconds, @Value("${meno.ai.embedding.batch:64}") int batch) {
        this.json = json;
        this.url = url;
        this.apiKey = apiKey;
        this.model = model;
        this.timeout = Duration.ofSeconds(timeoutSeconds);
        this.batch = Math.max(1, batch);
    }

    @Override
    public boolean available() {
        return !url.isBlank() && !apiKey.isBlank() && !model.isBlank();
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        if (!available()) {
            throw new LlmUnavailableException("no embedding provider is configured");
        }
        List<float[]> out = new ArrayList<>(texts.size());
        for (int from = 0; from < texts.size(); from += batch) {
            out.addAll(call(texts.subList(from, Math.min(texts.size(), from + batch))));
        }
        return out;
    }

    private List<float[]> call(List<String> texts) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(timeout).header("Authorization", "Bearer " + apiKey).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("model", model, "input", texts)))).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new LlmUnavailableException("embedding provider answered " + response.statusCode());
            }
            JsonNode data = json.readTree(response.body()).path("data");
            if (data.size() != texts.size()) {
                throw new LlmUnavailableException("embedding provider returned " + data.size() + " vectors for " + texts.size() + " texts");
            }
            List<float[]> out = new ArrayList<>();
            for (JsonNode item : data) {
                JsonNode vector = item.path("embedding");
                if (!vector.isArray() || vector.isEmpty()) {
                    throw new LlmUnavailableException("embedding provider returned no vector");
                }
                float[] v = new float[vector.size()];
                for (int i = 0; i < v.length; i++) {
                    v[i] = (float) vector.get(i).asDouble();
                }
                out.add(v);
            }
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmUnavailableException("interrupted");
        } catch (IOException | tools.jackson.core.JacksonException | IllegalArgumentException e) {
            throw new LlmUnavailableException("embedding provider call failed: " + e.getClass().getSimpleName());
        }
    }
}
