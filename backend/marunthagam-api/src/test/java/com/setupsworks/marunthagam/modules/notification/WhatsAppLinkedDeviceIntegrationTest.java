package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** ADR-0032: WhatsApp through a linked phone, against a stand-in gateway: consent, text, limit, reports, cross-tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=walink-terms",
        "meno.whatsapp.gateway.secret=walink-test-secret-0123456789-abcdef"
})
@AutoConfigureMockMvc
class WhatsAppLinkedDeviceIntegrationTest {

    private static final String SECRET = "walink-test-secret-0123456789-abcdef";
    private static final String URL = "/api/v1/whatsapp-linked-device";
    private static final List<String> SENT = new CopyOnWriteArrayList<>();
    private static final HttpServer GATEWAY = gateway();

    private static HttpServer gateway() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/sessions", x -> {
                boolean message = x.getRequestURI().getPath().endsWith("/messages");
                if (message) {
                    SENT.add(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                }
                byte[] body = (message ? "{\"messageId\":\"WA" + SENT.size() + "\"}"
                        : "{\"state\":\"CONNECTED\",\"qr\":null,\"phone\":\"919800012345\"}").getBytes(StandardCharsets.UTF_8);
                x.getResponseHeaders().add("Content-Type", "application/json");
                x.sendResponseHeaders(200, body.length);
                x.getResponseBody().write(body);
                x.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void address(DynamicPropertyRegistry registry) {
        registry.add("meno.whatsapp.gateway.url", () -> "http://127.0.0.1:" + GATEWAY.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        GATEWAY.stop(0);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    WhatsAppSender sender;

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void send(SignedUp who) {
        send(who, "bill_ready", List.of("INV-1", "120.00"));
    }

    private void send(SignedUp who, String template, List<String> values) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            sender.send(new WhatsAppSender.OutgoingWhatsApp("9876543210", template, values, "log"));
            return null;
        });
    }

    private <T> T one(SignedUp who, String sql, Class<T> type) {
        return TenantContext.callAsSystem(() -> jdbc.queryForObject(sql, type, who.tenantId()));
    }

    private static String sign(String timestamp, String body) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aBusinessSendsThroughItsOwnLinkedPhone() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "walink", "walink-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "walink2", "walink-terms");

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.provider").value("CLOUD_API"))
                .andExpect(jsonPath("$.available").value(true)).andExpect(jsonPath("$.linked").value(false));
        call(put("/api/v1/whatsapp-provider").contentType(MediaType.APPLICATION_JSON).content("{\"provider\":\"SMOKE\"}"), owner)
                .andExpect(status().isBadRequest());
        call(put("/api/v1/whatsapp-provider").contentType(MediaType.APPLICATION_JSON).content("{\"provider\":\"LINKED_DEVICE\"}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.provider").value("LINKED_DEVICE"));

        // The risk must be accepted.
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"acceptRisk\":false,\"dailyLimit\":1}"), owner)
                .andExpect(status().isBadRequest());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"acceptRisk\":true,\"dailyLimit\":2}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONNECTED"))
                .andExpect(jsonPath("$.phoneLast4").value("2345"));

        // A template of the business's own with no words sends nothing.
        assertThatThrownBy(() -> send(owner, "my_own_wording", List.of())).isInstanceOf(MarunthagamException.class)
                .hasMessageContaining("Write the message text");
        assertThat(SENT).isEmpty();
        // A library message needs no setup: the ready-made words go, filled in and signed.
        send(owner, "payment_reminder", List.of("INV-0", "50.00", "01 Jan 2027"));
        assertThat(SENT).singleElement().asString().contains("Rs 50.00 is to be paid on bill INV-0").doesNotContain("{{");
        call(post("/api/v1/whatsapp-usage/templates").contentType(MediaType.APPLICATION_JSON).content(
                "{\"id\":\"%s\",\"name\":\"bill_ready\",\"language\":\"en\",\"category\":\"UTILITY\",\"status\":\"APPROVED\",\"body\":\"Bill {{1}}: Rs {{2}}\"}"
                        .formatted(UUID.randomUUID())), owner).andExpect(status().isCreated()).andExpect(jsonPath("$.body").value("Bill {{1}}: Rs {{2}}"));

        send(owner);
        assertThat(SENT).hasSize(2).last().asString().contains("919876543210").contains("Bill INV-1: Rs 120.00");
        // The daily limit (2) holds the next one.
        send(owner);
        assertThat(SENT).hasSize(2);

        // A delivery report counts only when signed and fresh.
        UUID device = one(owner, "select id from whatsapp_linked_device where tenant_id = ?", UUID.class);
        String report = "{\"events\":[{\"type\":\"DELIVERY\",\"messageId\":\"WA1\",\"status\":\"DELIVERED\"}]}";
        String now = String.valueOf(System.currentTimeMillis());
        String hook = "/api/v1/public/whatsapp-gateway/" + device;
        mvc.perform(post(hook).header("X-Meno-Timestamp", now).header("X-Meno-Signature", "sha256=00").content(report))
                .andExpect(status().isForbidden());
        mvc.perform(post(hook).header("X-Meno-Timestamp", "1000").header("X-Meno-Signature", sign("1000", report)).content(report))
                .andExpect(status().isForbidden());
        mvc.perform(post(hook).header("X-Meno-Timestamp", now).header("X-Meno-Signature", sign(now, report)).content(report))
                .andExpect(status().isOk());
        assertThat(one(owner, "select status from whatsapp_delivery where tenant_id = ? and provider_message_id = 'WA1'", String.class)).isEqualTo("DELIVERED");

        // The library adds every message with its wording, once; a linked phone needs no approval.
        String library = "/api/v1/whatsapp-usage/library";
        call(get(library), owner).andExpect(jsonPath("$.length()").value(12))
                // The business's own bill_ready already counts, and adding must not overwrite its words.
                .andExpect(jsonPath("$[?(@.added==true)].code").value(org.hamcrest.Matchers.contains("BILL")));
        for (int i = 0; i < 2; i++) {
            call(post(library).contentType(MediaType.APPLICATION_JSON).content("{}"), owner).andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.added==false)].code").isEmpty());
        }
        assertThat(one(owner, "select count(*) from whatsapp_template where tenant_id = ? and body is not null and status = 'APPROVED'", Long.class)).isEqualTo(12L);
        assertThat(one(owner, "select body from whatsapp_template where tenant_id = ? and name = 'bill_ready'", String.class)).isEqualTo("Bill {{1}}: Rs {{2}}");
        // Through the Cloud API it starts as a draft, and wording only a linked phone can send is refused.
        call(get(library), other).andExpect(jsonPath("$[?(@.added==true)].code").isEmpty());
        call(post(library).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"OWNER_DIGEST\"}"), other).andExpect(status().isBadRequest());
        call(post(library).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"BILL\"}"), other).andExpect(status().isOk());
        assertThat(one(other, "select status from whatsapp_template where tenant_id = ?", String.class)).isEqualTo("DRAFT");

        // Another business sees none of it and unlinking its own touches nothing.
        call(get(URL), other).andExpect(jsonPath("$.linked").value(false)).andExpect(jsonPath("$.provider").value("CLOUD_API"))
                .andExpect(jsonPath("$.sentToday").value(0));
        call(delete(URL), other).andExpect(status().isOk());
        call(get(URL), owner).andExpect(jsonPath("$.linked").value(true));
        call(delete(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("LOGGED_OUT"))
                .andExpect(jsonPath("$.linked").value(false));
    }
}
