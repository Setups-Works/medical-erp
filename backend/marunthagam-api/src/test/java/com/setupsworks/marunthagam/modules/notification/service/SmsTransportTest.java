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
    void fast2SmsSendsOnlyRegisteredTextAndARefusalSaysWhyWithoutTheNumber() throws Exception {
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<String> auth = new AtomicReference<>();
        int[] status = { 200 };
        String[] answer = { "{\"return\":true,\"request_id\":\"abc\",\"message\":[\"Message sent successfully\"]}" };
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/dev/bulkV2", ex -> {
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            auth.set(ex.getRequestHeaders().getFirst("Authorization"));
            byte[] out = answer[0].getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status[0], out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        try {
            var platform = new SmsProperties.Platform("MENOHQ", "1234567890123", java.util.Map.of("verification", "1107000000000009", "invitation", ""));
            ConfiguredSmsSender sender = new ConfiguredSmsSender(new SmsProperties("fast2sms", new SmsProperties.Http("", "", 5), DLT,
                    new SmsProperties.Fast2Sms("http://127.0.0.1:" + server.getAddress().getPort() + "/dev/bulkV2", "test-key", 5), platform), JsonMapper.builder().build());

            // A pharmacy's own message, with its own registration.
            sender.send(new OutgoingSms("+919876543210", "Hello Sample", "Hello Sample", "TESTHQ", "9994567890123", "1107000000000001"));
            assertThat(auth.get()).isEqualTo("test-key");
            assertThat(body.get()).contains("\"route\":\"dlt_manual\"").contains("\"sender_id\":\"TESTHQ\"").contains("\"entity_id\":\"9994567890123\"")
                    .contains("\"template_id\":\"1107000000000001\"").contains("\"numbers\":\"9876543210\"").contains("\"message\":\"Hello Sample\"");

            // Ours: only a kind with a template goes out.
            assertThat(sender.ready("VERIFICATION")).isTrue();
            assertThat(sender.ready("INVITATION")).isFalse();
            assertThat(sender.ready("ALERT")).isFalse();
            sender.send(OutgoingSms.platform("VERIFICATION", "+919876543210", "123456 is your code", "code"));
            assertThat(body.get()).contains("\"sender_id\":\"MENOHQ\"").contains("\"template_id\":\"1107000000000009\"");
            body.set(null);
            assertThatThrownBy(() -> sender.send(OutgoingSms.platform("ALERT", "+919876543210", "Low stock", "Low stock"))).hasMessageContaining("no registered DLT template");
            assertThat(body.get()).isNull();

            status[0] = 400;
            answer[0] = "{\"return\":false,\"status_code\":424,\"message\":\"Invalid Template for 9876543210\"}";
            assertThatThrownBy(() -> sender.send(new OutgoingSms("+919876543210", "x", "x", "TESTHQ", "9994567890123", "1107000000000001")))
                    .hasMessageContaining("Invalid Template").hasMessageNotContaining("9876543210");
            // 200 is not enough: the answer must say it was accepted.
            status[0] = 200;
            assertThatThrownBy(() -> sender.send(new OutgoingSms("+919876543210", "x", "x", "TESTHQ", "9994567890123", "1107000000000001"))).isInstanceOf(IllegalStateException.class);
            answer[0] = "<html>";
            assertThatThrownBy(() -> sender.send(new OutgoingSms("+919876543210", "x", "x", "TESTHQ", "9994567890123", "1107000000000001"))).hasMessageContaining("no reason given");
        } finally {
            server.stop(0);
        }
        assertThatThrownBy(() -> new ConfiguredSmsSender(new SmsProperties("fast2sms", new SmsProperties.Http("", "", 5), DLT), JsonMapper.builder().build())).isInstanceOf(IllegalStateException.class);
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
