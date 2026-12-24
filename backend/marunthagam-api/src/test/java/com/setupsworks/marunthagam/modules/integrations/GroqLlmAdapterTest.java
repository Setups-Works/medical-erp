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
import java.util.Map;

import com.setupsworks.marunthagam.modules.integrations.api.LlmClient;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import tools.jackson.databind.json.JsonMapper;

/** AIA-03 against a local fake of the provider: what is sent, how tool calls are read, retries and friendly failure. No real provider. */
class GroqLlmAdapterTest {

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

    private void with(String key, java.util.function.Consumer<LlmClient> test) {
        new ApplicationContextRunner().withBean(JsonMapper.class, () -> JsonMapper.builder().build()).withUserConfiguration(adapterClass())
                .withPropertyValues("meno.ai.url=http://127.0.0.1:" + server.getAddress().getPort() + "/chat", "meno.ai.api-key=" + key, "meno.ai.model=test-model", "meno.ai.retries=1", "meno.ai.max-tokens=100")
                .run(c -> test.accept(c.getBean(LlmClient.class)));
    }

    private static Class<?> adapterClass() {
        try {
            return Class.forName("com.setupsworks.marunthagam.modules.integrations.service.GroqLlmAdapter");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void sendsTheToolsAndReadsAToolCallThenRetriesOnlyServerFaults() {
        replies.add(new Object[] { 500, "{}" });
        replies.add(new Object[] { 200, "{\"choices\":[{\"message\":{\"content\":null,\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":{\"name\":\"get_sales_summary\",\"arguments\":\"{}\"}}]}}],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":5}}" });
        with("sk-test", llm -> {
            assertThat(llm.available()).isTrue();
            var reply = llm.chat(List.of(LlmClient.Message.of("user", "hi")), List.of(new LlmClient.Tool("get_sales_summary", "d", Map.of("type", "object"))));
            assertThat(reply.toolCalls()).extracting(LlmClient.ToolCall::name).containsExactly("get_sales_summary");
            assertThat(reply.tokensIn()).isEqualTo(12);
        });
        assertThat(requests).hasSize(2);
        assertThat(requests.getFirst()).contains("\"model\":\"test-model\"", "get_sales_summary", "\"max_tokens\":100");
        assertThat(keys).containsOnly("Bearer sk-test");

        replies.add(new Object[] { 401, "{}" });
        with("sk-bad", llm -> assertThatThrownBy(() -> llm.chat(List.of(LlmClient.Message.of("user", "x")), List.of())).isInstanceOf(LlmClient.LlmUnavailableException.class));
        assertThat(requests).hasSize(3);
        replies.add(new Object[] { 200, "not json" });
        with("sk-test", llm -> assertThatThrownBy(() -> llm.chat(List.of(LlmClient.Message.of("user", "x")), List.of())).isInstanceOf(LlmClient.LlmUnavailableException.class));
    }

    @Test
    void withoutAKeyItSaysSoAndSendsNothing() {
        with("", llm -> {
            assertThat(llm.available()).isFalse();
            assertThatThrownBy(() -> llm.chat(List.of(), List.of())).isInstanceOf(LlmClient.LlmUnavailableException.class);
        });
        assertThat(requests).isEmpty();
    }
}
