package com.setupsworks.marunthagam.modules.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.setupsworks.marunthagam.modules.notification.api.SmsSender.OutgoingSms;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The http SMS transport against a local gateway, and the DLT template rendering rules. Synthetic data only. */
class SmsTransportTest {

    private static final SmsProperties.Dlt DLT = new SmsProperties.Dlt(10, 600, 20, 30);

    @Test
    void theHttpTransportPostsTheMessageWithTheDltFieldsAndABearerKeyAndFailsOnANon2xxAnswer() throws Exception {
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<String> auth = new AtomicReference<>();
        int[] answer = { 200 };
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/send", ex -> {
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            auth.set(ex.getRequestHeaders().getFirst("Authorization"));
            ex.sendResponseHeaders(answer[0], -1);
            ex.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/send";
            ConfiguredSmsSender sender = new ConfiguredSmsSender(new SmsProperties("http", new SmsProperties.Http(url, "test-key", 5), DLT), JsonMapper.builder().build());
            assertThat(sender.enabled()).isTrue();
            sender.send(new OutgoingSms("+919876543210", "Hello Sample", "Hello Sample", "MENOHQ", "1234567890123", "1107000000000001"));
            assertThat(auth.get()).isEqualTo("Bearer test-key");
            assertThat(body.get()).contains("\"to\":\"+919876543210\"").contains("\"senderId\":\"MENOHQ\"").contains("\"entityId\":\"1234567890123\"").contains("\"templateId\":\"1107000000000001\"").contains("Hello Sample");
            answer[0] = 500;
            assertThatThrownBy(() -> sender.send(new OutgoingSms("+919876543210", "x"))).isInstanceOf(IllegalStateException.class).hasMessageContaining("500");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void anUnknownProviderOrAnHttpProviderWithoutAKeyFailsStartUp() {
        JsonMapper json = JsonMapper.builder().build();
        assertThatThrownBy(() -> new ConfiguredSmsSender(new SmsProperties("carrier-pigeon", new SmsProperties.Http("", "", 5), DLT), json)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new ConfiguredSmsSender(new SmsProperties("http", new SmsProperties.Http("http://x", "", 5), DLT), json)).isInstanceOf(IllegalStateException.class);
        assertThat(new ConfiguredSmsSender(new SmsProperties("none", new SmsProperties.Http("", "", 5), DLT), json).enabled()).isFalse();
    }

    @Test
    void aTemplateIsFilledVariableByVariableAndAMismatchIsRefused() {
        TenantSmsService service = new TenantSmsService(null, null, new SmsProperties("none", new SmsProperties.Http("", "", 5), DLT), null, null);
        assertThat(service.render("Hi {#var#}, {#var#} is in. Visit us.", List.of("Asha", "Rare tab"))).isEqualTo("Hi Asha, Rare tab is in. Visit us.");
        assertThatThrownBy(() -> service.render("Hi {#var#}", List.of("a", "b"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("1 variables");
        assertThatThrownBy(() -> service.render("Hi {#var#}", List.of("a very long value indeed"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.render("Hi {#var#}", List.of(" "))).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.render("No variables here", List.of())).isEqualTo("No variables here");
        assertThat(TenantSmsService.mask("+919876543210")).isEqualTo("******3210");
    }
}
