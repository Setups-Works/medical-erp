package com.setupsworks.marunthagam.modules.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.setupsworks.marunthagam.modules.integrations.api.EmbeddingClient;
import com.setupsworks.marunthagam.modules.integrations.api.LlmClient;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import tools.jackson.databind.json.JsonMapper;

/** AIA-12 against a local fake of the embeddings endpoint. No real provider. */
class OpenAiEmbeddingAdapterTest {

    private HttpServer server;
    private final Deque<Object[]> replies = new ArrayDeque<>();
    private final List<String> requests = new ArrayList<>();
    private final List<String> keys = new ArrayList<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", x -> {
            requests.add(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            keys.add(x.getRequestHeaders().getFirst("Authorization"));
            Object[] next = replies.pop();
            byte[] body = ((String) next[1]).getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders((int) next[0], body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void with(String key, java.util.function.Consumer<EmbeddingClient> test) throws ClassNotFoundException {
        new ApplicationContextRunner().withBean(JsonMapper.class, () -> JsonMapper.builder().build()).withUserConfiguration(Class.forName("com.setupsworks.marunthagam.modules.integrations.service.OpenAiEmbeddingAdapter"))
                .withPropertyValues("meno.ai.embedding.url=http://127.0.0.1:" + server.getAddress().getPort() + "/chat", "meno.ai.embedding.api-key=" + key, "meno.ai.embedding.model=test-embed", "meno.ai.embedding.batch=2")
                .run(c -> test.accept(c.getBean(EmbeddingClient.class)));
    }

    @Test
    void sendsInBatchesAndReadsVectorsInOrderAndRefusesAShortAnswer() throws ClassNotFoundException {
        replies.add(new Object[] { 200, "{\"data\":[{\"embedding\":[1,0]},{\"embedding\":[0,1]}]}" });
        replies.add(new Object[] { 200, "{\"data\":[{\"embedding\":[0.5,0.5]}]}" });
        with("k", e -> assertThat(e.embed(List.of("a", "b", "c"))).hasSize(3).last().isEqualTo(new float[] { 0.5f, 0.5f }));
        assertThat(requests).hasSize(2);
        assertThat(requests.getFirst()).contains("\"model\":\"test-embed\"", "\"input\":[\"a\",\"b\"]");
        assertThat(keys).containsOnly("Bearer k");
        for (Object[] bad : new Object[][] { { 500, "{}" }, { 200, "{\"data\":[]}" }, { 200, "nonsense" } }) {
            replies.add(bad);
            with("k", e -> assertThatThrownBy(() -> e.embed(List.of("a"))).isInstanceOf(LlmClient.LlmUnavailableException.class));
        }
        with("", e -> assertThat(e.available()).isFalse());
    }
}
