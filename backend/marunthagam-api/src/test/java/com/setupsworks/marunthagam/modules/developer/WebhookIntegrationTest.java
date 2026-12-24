package com.setupsworks.marunthagam.modules.developer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.developer.service.WebhookDelivery;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.sales.api.SalePosted;
import com.setupsworks.marunthagam.modules.sales.api.SalesOrderAnswered;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Webhooks (ADM-12) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.developer.webhook.allow-insecure=true",
        "meno.developer.webhook.poll-ms=3600000",
        "meno.security.vault.wrapping-keyring=k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "meno.security.vault.key-id=k1",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class WebhookIntegrationTest {

    private static final String URL = "/api/v1/webhooks";
    private static final String ONE = "/api/v1/webhooks/{id}";
    private static final String RENEW = "/api/v1/webhooks/{id}/renew";
    private static final String TEST = "/api/v1/webhooks/{id}/test";
    private static final String MESSAGES = "/api/v1/webhooks/{id}/messages";
    private static final String ALL = "/api/v1/webhooks/messages";
    private static final String AGAIN = "/api/v1/webhooks/{id}/messages/{messageId}/again";

    @Test
    void sendsSignedMessagesTriesAgainAndStaysInsideTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "hooka", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "hookb", "items-terms");
        AtomicInteger answer = new AtomicInteger(200);
        List<String> bodies = new CopyOnWriteArrayList<>();
        List<String> signatures = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", x -> {
            bodies.add(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            signatures.add(x.getRequestHeaders().getFirst("X-Meno-Signature"));
            x.sendResponseHeaders(answer.get(), -1);
            x.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/hook";
            String made = call(post(URL), a.bearer(), "{\"name\":\"Shop\",\"url\":\"" + url + "\",\"events\":[\"bill.posted\"]}")
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            String id = JsonPath.read(made, "$.webhook.id");
            String secret = JsonPath.read(made, "$.secret");

            UUID bill = UUID.randomUUID();
            TenantContext.callAs(a.tenantId(), a.userId(), () -> {
                events.publishEvent(new SalePosted(a.tenantId(), bill));
                events.publishEvent(new SalesOrderAnswered(a.tenantId(), UUID.randomUUID(), true, null)); // not asked for
                return null;
            });
            delivery.deliverDue();
            assertThat(bodies).hasSize(1);
            assertThat(JsonPath.<String>read(bodies.get(0), "$.path")).isEqualTo("/api/v1/sales/invoices/" + bill);
            String stamp = signatures.get(0).substring(2, signatures.get(0).indexOf(','));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            assertThat(signatures.get(0)).endsWith("v1=" + HexFormat.of().formatHex(mac.doFinal((stamp + "." + bodies.get(0)).getBytes(StandardCharsets.UTF_8))));

            // A refusal waits for the next try; "again" sends it at once with the same id.
            answer.set(500);
            call(post(TEST, id), a.bearer(), null).andExpect(status().isOk());
            delivery.deliverDue();
            String failed = call(get(MESSAGES, id).param("status", "FAILED"), a.bearer(), null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].answerStatus").value(500)).andReturn().getResponse().getContentAsString();
            answer.set(204);
            String message = JsonPath.read(failed, "$.items[0].id");
            call(post(AGAIN, id, message), a.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WAITING"));
            delivery.deliverDue();
            assertThat(JsonPath.<String>read(bodies.get(bodies.size() - 1), "$.id")).isEqualTo(message);
            call(get(URL), a.bearer(), null).andExpect(jsonPath("$.items[0].failed").value(0)).andExpect(jsonPath("$.items[0].secretHint").value(secret.substring(secret.length() - 4)));

            // Another business and a person without the permission get nowhere.
            call(get(URL), b.bearer(), null).andExpect(jsonPath("$.items").isEmpty());
            call(get(ALL).param("event", "bill.posted"), a.bearer(), null).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].webhookId").value(id));
            call(get(ALL), b.bearer(), null).andExpect(jsonPath("$.items").isEmpty());
            call(get(MESSAGES, id), b.bearer(), null).andExpect(status().isNotFound());
            call(post(TEST, id), b.bearer(), null).andExpect(status().isNotFound());
            call(post(RENEW, id), b.bearer(), null).andExpect(status().isNotFound());
            call(post(AGAIN, id, message), b.bearer(), null).andExpect(status().isNotFound());
            call(delete(ONE, id), b.bearer(), null).andExpect(status().isNotFound());
            call(put(ONE, id).header("If-Match", "\"0\""), b.bearer(), "{\"name\":\"x\",\"url\":\"" + url + "\",\"events\":[\"bill.posted\"]}").andExpect(status().isNotFound());
            call(get(URL), staffBearer(a, "BILLING_OPERATOR"), null).andExpect(status().isForbidden());

            // Switched off: nothing is queued.
            call(put(ONE, id).header("If-Match", "\"0\""), a.bearer(), "{\"name\":\"Shop\",\"url\":\"" + url + "\",\"events\":[\"bill.posted\"],\"enabled\":false}").andExpect(status().isOk());
            call(post(TEST, id), a.bearer(), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DEVELOPER_WEBHOOK_OFF"));
            call(delete(ONE, id), a.bearer(), null).andExpect(status().isNoContent());
        } finally {
            server.stop(0);
        }
        call(post(URL), a.bearer(), "{\"name\":\"x\",\"url\":\"ftp://example.com\",\"events\":[\"bill.posted\"]}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DEVELOPER_WEBHOOK_URL_INVALID"));
        call(post(URL), a.bearer(), "{\"name\":\"x\",\"url\":\"http://example.com\",\"events\":[\"all.things\"]}").andExpect(jsonPath("$.code").value("DEVELOPER_EVENT_UNKNOWN"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    WebhookDelivery delivery;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;
}
