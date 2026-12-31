package com.setupsworks.marunthagam.modules.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/** POS-08 through the business's own Razorpay account, against a stand-in for Razorpay Payment Links. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=cp-terms", "meno.rate-limit.enabled=false",
        "meno.security.vault.wrapping-keyring=k1:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "meno.security.vault.key-id=k1" })
@AutoConfigureMockMvc
class CounterPaymentIntegrationTest {

    private static final String PATH = "/api/v1/counter-payments";
    private static final Map<String, String> LINKS = new ConcurrentHashMap<>();
    private static final AtomicInteger CREATED = new AtomicInteger();
    private static volatile String lastBody = "";
    private static volatile boolean refuse;
    private static volatile boolean qrAllowed;
    private static volatile String qrPayment;
    private static final HttpServer PROVIDER = provider();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static void stub(DynamicPropertyRegistry registry) {
        registry.add("meno.payment.gateway.api-url", () -> "http://127.0.0.1:" + PROVIDER.getAddress().getPort() + "/v1");
        registry.add("meno.payment.gateway.image-hosts", () -> "127.0.0.1");
    }

    @AfterAll
    static void stop() {
        PROVIDER.stop(0);
    }

    @Test
    void asksOnceSeesThePaymentAndKeepsBusinessesApart() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cpa", "cp-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "cpb", "cp-terms");
        UUID branch = CrossTenantSupport.mainBranch(jdbc, a);
        mvc.perform(get(PATH + "/gateway").header("Authorization", a.bearer())).andExpect(jsonPath("$.ready").value(false));
        ask(a, branch, "84.00", "key-before-1").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_GATEWAY_OFF"));
        connect(a);
        connect(b);
        mvc.perform(get(PATH + "/gateway").header("Authorization", a.bearer()))
                .andExpect(jsonPath("$.ready").value(true)).andExpect(jsonPath("$.testMode").value(true))
                .andExpect(jsonPath("$.keyId").doesNotExist());

        int before = CREATED.get();
        String id = JsonPath.read(ask(a, branch, "84.00", "key-first-1").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("WAITING")).andExpect(jsonPath("$.url").exists())
                .andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(lastBody).contains("\"amount\":8400").contains("\"upi\":true").contains("\"card\":false");
        ask(a, branch, "84.00", "key-first-1").andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        assertThat(CREATED.get()).isEqualTo(before + 1);
        ask(a, branch, "85.00", "key-first-1").andExpect(status().isUnprocessableContent());
        ask(a, branch, "0.50", "key-small-1").andExpect(status().isUnprocessableContent());

        // Another business can neither ask on this branch nor see or stop this payment.
        ask(b, branch, "84.00", "key-other-1").andExpect(status().isNotFound());
        act(b, id, "check").andExpect(status().isNotFound());
        act(b, id, "cancel").andExpect(status().isNotFound());

        act(a, id, "check").andExpect(jsonPath("$.status").value("WAITING"));
        LINKS.replaceAll((link, s) -> "paid");
        // Paid a moment before it was cancelled: the money is reported, not lost.
        act(a, id, "cancel").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paymentId").exists());
        act(a, id, "check").andExpect(jsonPath("$.status").value("PAID"));
    }

    @Test
    void anUnpaidRequestCanBeStoppedAndARefusalIsSaid() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cpc", "cp-terms");
        UUID branch = CrossTenantSupport.mainBranch(jdbc, a);
        connect(a);
        String id = JsonPath.read(ask(a, branch, "10", "key-stop-1").andReturn().getResponse().getContentAsString(), "$.id");
        act(a, id, "cancel").andExpect(jsonPath("$.status").value("CANCELLED"));
        refuse = true;
        try {
            ask(a, branch, "10", "key-refused-1").andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("PAYMENT_GATEWAY_UNAVAILABLE"));
        } finally {
            refuse = false;
        }
    }

    @Test
    void liveKeysMakeAUpiQrAndFallBackToALinkUntilRazorpayAllowsIt() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cpd", "cp-terms");
        UUID branch = CrossTenantSupport.mainBranch(jdbc, a);
        connect(a, "rzp_" + "live_stub0000");
        qrAllowed = false;
        ask(a, branch, "20", "key-link-1").andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("LINK"));
        qrAllowed = true;
        String id = JsonPath.read(ask(a, branch, "20.50", "key-qr-1").andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("UPI_QR"))
                .andExpect(jsonPath("$.image").value("data:image/png;base64,AQID"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(lastBody).contains("\"payment_amount\":2050").contains("\"usage\":\"single_use\"")
                .contains("\"fixed_amount\":true");
        act(a, id, "check").andExpect(jsonPath("$.status").value("WAITING"));
        qrPayment = "authorized";
        act(a, id, "check").andExpect(jsonPath("$.status").value("WAITING"));
        qrPayment = "captured";
        act(a, id, "check").andExpect(jsonPath("$.status").value("PAID")).andExpect(jsonPath("$.paymentId").value("pay_qr1"));
        qrPayment = null;
        String second = JsonPath.read(ask(a, branch, "20.50", "key-qr-2").andReturn().getResponse().getContentAsString(), "$.id");
        act(a, second, "cancel").andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    private void connect(SignedUp who) throws Exception {
        connect(who, "rzp_test_stub0000");
    }

    private void connect(SignedUp who, String keyId) throws Exception {
        mvc.perform(put("/api/v1/payment-gateway").header("Authorization", who.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"keyId\":\"" + keyId + "\",\"keySecret\":\"stub-secret\",\"enabled\":true}"))
                .andExpect(status().isOk());
    }

    private ResultActions ask(SignedUp who, UUID branch, String amount, String key) throws Exception {
        return mvc.perform(post(PATH).header("Authorization", who.bearer()).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"branchId\":\"" + branch + "\",\"amount\":\"" + amount + "\"}"));
    }

    private ResultActions act(SignedUp who, String id, String what) throws Exception {
        return mvc.perform(post(PATH + "/" + id + "/" + what).header("Authorization", who.bearer()));
    }

    private static void answer(com.sun.net.httpserver.HttpExchange exchange, int code, String type, byte[] out) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(code, out.length);
        exchange.getResponseBody().write(out);
        exchange.close();
    }

    private static HttpServer provider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/payment_links", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String[] parts = exchange.getRequestURI().getPath().split("/");
                int code = 200;
                String id = parts.length > 3 ? parts[3] : "plink_stub" + CREATED.incrementAndGet();
                if (refuse) {
                    code = 401;
                } else if (parts.length == 3) {
                    lastBody = body;
                    LINKS.put(id, "created");
                } else if (parts.length == 5) {
                    if ("created".equals(LINKS.get(id))) {
                        LINKS.put(id, "cancelled");
                    } else {
                        code = 400;
                    }
                }
                String payments = "paid".equals(LINKS.get(id)) ? "[{\"payment_id\":\"pay_" + id
                        + "\",\"status\":\"captured\",\"created_at\":1700000000}]" : "null";
                byte[] out = ("{\"id\":\"" + id + "\",\"short_url\":\"https://rzp.io/i/" + id + "\",\"status\":\""
                        + LINKS.get(id) + "\",\"payments\":" + payments + "}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(code, out.length);
                exchange.getResponseBody().write(out);
                exchange.close();
            });
            server.createContext("/i/qr", exchange -> answer(exchange, 200, "image/png", new byte[] { 1, 2, 3 }));
            server.createContext("/v1/payments/qr_codes", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String path = exchange.getRequestURI().getPath();
                if (path.endsWith("qr_codes")) {
                    lastBody = body;
                }
                String json = path.endsWith("/payments")
                        ? "{\"items\":[{\"id\":\"pay_qr1\",\"amount\":2050,\"status\":\"" + qrPayment + "\",\"created_at\":1700000000}]}"
                        : "{\"id\":\"qr_stub1\",\"image_url\":\"http://127.0.0.1:" + server.getAddress().getPort() + "/i/qr\",\"status\":\""
                                + (path.endsWith("/close") ? "closed\",\"close_reason\":\"on_demand" : "active")
                                + "\",\"payments_amount_received\":" + (qrPayment == null ? 0 : 2050) + "}";
                answer(exchange, qrAllowed ? 200 : 400, "application/json", json.getBytes(StandardCharsets.UTF_8));
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
