package com.setupsworks.marunthagam.modules.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.setupsworks.marunthagam.modules.notification.api.PushSender.Push;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.Receipt;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.Result;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.State;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The Expo adapter against a stub that answers as Expo's documentation says; never the real service. */
class ConfiguredPushSenderTest {

    private record Answer(int status, String body) {
    }

    private record Call(String path, String authorization, JsonNode body) {
    }

    private final JsonMapper json = JsonMapper.builder().build();
    private final Deque<Answer> answers = new ArrayDeque<>();
    private final List<Call> calls = new ArrayList<>();
    private HttpServer server;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.add(new Call(exchange.getRequestURI().getPath(), exchange.getRequestHeaders().getFirst("Authorization"), json.readTree(exchange.getRequestBody().readAllBytes())));
            Answer answer = answers.pop();
            byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(answer.status(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private ConfiguredPushSender sender(String provider, String key, int maxPerCall) {
        return new ConfiguredPushSender(new PushProperties(provider, new PushProperties.Expo("http://127.0.0.1:" + server.getAddress().getPort(), key, 5, maxPerCall, 2, 1)), json);
    }

    private static Push push(String token) {
        return new Push(token, "An approval is waiting", "APPROVAL_REQUEST", "/admin/approvals");
    }

    @Test
    void sendsInPartsAndReadsEachTicket() {
        answers.add(new Answer(200, """
                {"data":[{"status":"ok","id":"t1"},{"status":"error","message":"\\"b\\" is not registered","details":{"error":"DeviceNotRegistered"}}]}"""));
        answers.add(new Answer(200, """
                {"data":[{"status":"error","message":"x","details":{"error":"MessageTooBig"}}]}"""));
        assertThat(sender("expo", "key", 2).send(List.of(push("a"), push("b"), push("c")))).containsExactly(new Result(State.ACCEPTED, "t1"), new Result(State.GONE, null), new Result(State.FAILED, null));

        assertThat(calls).extracting(Call::path).containsExactly("/send", "/send");
        assertThat(calls.getFirst().authorization()).isEqualTo("Bearer key");
        JsonNode first = calls.getFirst().body().path(0);
        assertThat(first.path("to").asString()).isEqualTo("a");
        assertThat(first.path("title").asString()).isEqualTo("An approval is waiting");
        assertThat(first.path("channelId").asString()).isEqualTo("alerts");
        assertThat(first.path("data").path("link").asString()).isEqualTo("/admin/approvals");
        assertThat(first.has("body")).isFalse();
    }

    @Test
    void triesAgainWhenBusyAndGivesUpOnARefusal() {
        answers.add(new Answer(429, "{}"));
        answers.add(new Answer(200, "{\"data\":[{\"status\":\"ok\",\"id\":\"t1\"}]}"));
        assertThat(sender("expo", "key", 100).send(List.of(push("a")))).containsExactly(new Result(State.ACCEPTED, "t1"));
        answers.add(new Answer(503, "{}"));
        answers.add(new Answer(503, "{}"));
        assertThatThrownBy(() -> sender("expo", "key", 100).send(List.of(push("a")))).hasMessageContaining("503");
        answers.add(new Answer(401, "{}"));
        assertThatThrownBy(() -> sender("expo", "key", 100).send(List.of(push("a")))).hasMessageContaining("401");
        assertThat(calls).hasSize(5);
    }

    @Test
    void readsReceipts() {
        answers.add(new Answer(200, """
                {"data":{"t1":{"status":"ok"},"t2":{"status":"error","details":{"error":"DeviceNotRegistered"}},"t3":{"status":"error","details":{"error":"InvalidCredentials"}}}}"""));
        assertThat(sender("expo", "key", 100).receipts(List.of("t1", "t2", "t3", "t4")))
                .containsOnly(java.util.Map.entry("t1", Receipt.DELIVERED), java.util.Map.entry("t2", Receipt.GONE), java.util.Map.entry("t3", Receipt.FAILED));
        assertThat(calls.getFirst().path()).isEqualTo("/getReceipts");
        assertThat(calls.getFirst().body().path("ids").size()).isEqualTo(4);
    }

    @Test
    void isOffUntilItsKeyIsSet() {
        ConfiguredPushSender off = sender("none", "", 100);
        assertThat(off.enabled()).isFalse();
        assertThat(off.send(List.of(push("a")))).isEmpty();
        assertThat(calls).isEmpty();
        assertThatThrownBy(() -> sender("expo", " ", 100)).hasMessageContaining("access-token");
        assertThatThrownBy(() -> sender("other", "key", 100)).hasMessageContaining("none or expo");
    }
}
