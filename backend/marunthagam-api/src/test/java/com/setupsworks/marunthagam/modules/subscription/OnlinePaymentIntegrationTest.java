package com.setupsworks.marunthagam.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.setupsworks.marunthagam.security.TenantContext;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/** ADM-10 online payment against a stand-in for Razorpay Payment Links. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=op-terms", "meno.rate-limit.enabled=false",
        "meno.platform-billing.gateway.key-id=rzp_test_stub0000", "meno.platform-billing.gateway.key-secret=stub-secret",
        "meno.platform-billing.gateway.webhook-secret=stub-webhook-secret" })
@AutoConfigureMockMvc
class OnlinePaymentIntegrationTest {

    /** Link id to status; a paid link also reports one captured payment of the amount it was made for. */
    private static final Map<String, String> LINKS = new ConcurrentHashMap<>();
    private static final Map<String, String> AMOUNTS = new ConcurrentHashMap<>();
    private static final AtomicInteger CREATED = new AtomicInteger();
    private static final HttpServer PROVIDER = provider();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static void stub(DynamicPropertyRegistry registry) {
        registry.add("meno.platform-billing.gateway.api-url",
                () -> "http://127.0.0.1:" + PROVIDER.getAddress().getPort() + "/v1");
    }

    @AfterAll
    static void stop() {
        PROVIDER.stop(0);
    }

    @Test
    void aSignedEventRecordsThePaymentOnce() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "opa", "op-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "opb", "op-terms");
        UUID invoice = invoice(a);
        String path = "/api/v1/subscription/invoices/" + invoice + "/payment-link";

        // Another business can neither pay nor check this invoice.
        mvc.perform(post(path).header("Authorization", b.bearer())).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/subscription/invoices/" + invoice + "/payment-check").header("Authorization", b.bearer()))
                .andExpect(status().isNotFound());

        int before = CREATED.get();
        mvc.perform(post(path).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").exists());
        mvc.perform(post(path).header("Authorization", a.bearer())).andExpect(status().isOk());
        assertThat(CREATED.get()).isEqualTo(before + 1);
        String link = asSystem(() -> jdbc.queryForObject(
                "select provider_link_id from platform_payment_link where invoice_id = ?", String.class, invoice));
        assertThat(AMOUNTS.get(link)).isEqualTo("118000");
        mvc.perform(get("/api/v1/subscription/invoices").header("Authorization", a.bearer()))
                .andExpect(jsonPath("$.onlinePayment").value(true)).andExpect(jsonPath("$.items[0].payUrl").exists());
        mvc.perform(get("/api/v1/subscription/invoices").header("Authorization", b.bearer()))
                .andExpect(jsonPath("$.items.length()").value(0));
        assertThat((int) TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.queryForObject(
                "select count(*) from platform_payment_link", Integer.class))).isZero();

        LINKS.put(link, "paid");
        String body = "{\"event\":\"payment_link.paid\",\"payload\":{\"payment_link\":{\"entity\":{\"id\":\"" + link + "\"}}}}";
        webhook(body, "0".repeat(64)).andExpect(status().isUnauthorized());
        assertThat(payments(invoice)).isZero();
        webhook(body, sign(body)).andExpect(status().isNoContent());
        webhook(body, sign(body)).andExpect(status().isNoContent());
        assertThat(payments(invoice)).isEqualTo(1);

        mvc.perform(get("/api/v1/subscription/invoices").header("Authorization", a.bearer()))
                .andExpect(jsonPath("$.items[0].status").value("PAID")).andExpect(jsonPath("$.items[0].paid").value("1180.0000"));
        mvc.perform(post(path).header("Authorization", a.bearer())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_INVOICE_NOT_PAYABLE"));
    }

    @Test
    void checkingRecordsAPaymentWhoseEventWasLost() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "opc", "op-terms");
        UUID invoice = invoice(a);
        mvc.perform(post("/api/v1/subscription/invoices/" + invoice + "/payment-link").header("Authorization", a.bearer()))
                .andExpect(status().isOk());
        LINKS.put(asSystem(() -> jdbc.queryForObject(
                "select provider_link_id from platform_payment_link where invoice_id = ?", String.class, invoice)), "paid");
        mvc.perform(post("/api/v1/subscription/invoices/" + invoice + "/payment-check").header("Authorization", a.bearer()))
                .andExpect(status().isNoContent());
        assertThat(payments(invoice)).isEqualTo(1);
    }

    private org.springframework.test.web.servlet.ResultActions webhook(String body, String signature) throws Exception {
        return mvc.perform(post("/api/v1/public/billing-gateway/webhook").contentType(MediaType.APPLICATION_JSON)
                .header("X-Razorpay-Signature", signature).content(body));
    }

    private static String sign(String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("stub-webhook-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    private int payments(UUID invoice) {
        return asSystem(() -> jdbc.queryForObject(
                "select count(*) from platform_invoice_payment where invoice_id = ? and source = 'GATEWAY'", Integer.class,
                invoice));
    }

    /** A plan, a license bound to the business and one unpaid invoice of 1,180. */
    private UUID invoice(SignedUp owner) {
        UUID plan = UUID.randomUUID();
        UUID license = UUID.randomUUID();
        UUID invoice = UUID.randomUUID();
        String suffix = invoice.toString().replace("-", "").substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        byte[] hash = new byte[32];
        new SecureRandom().nextBytes(hash);
        asSystem(() -> {
            jdbc.update("""
                    insert into plan (id, code, name, edition, duration_months, grace_days, list_price, valid_from,
                        created_at, updated_at)
                    values (?, ?, 'Test plan', 'BOTH', 12, 15, 1000, current_date, now(), now())""", plan, "OP_" + suffix);
            jdbc.update("""
                    insert into license (id, key_hash, key_last4, plan_id, buyer_name, edition, grace_days, starts_at,
                        expires_at, status, tenant_id, activated_at, created_at, updated_at)
                    values (?, ?, 'ABCD', ?, 'Test buyer', 'BOTH', 15, current_date, current_date + 365, 'ACTIVE', ?,
                        now(), now(), now())""", license, hash, plan, owner.tenantId());
            jdbc.update("""
                    insert into platform_invoice (id, kind, number, fy, issued_on, license_id, tenant_id, idempotency_key,
                        supplier_name, supplier_address, supplier_gstin, buyer_name, buyer_address, buyer_state_code,
                        buyer_state_name, description, sac_code, gst_rate, taxable, cgst, sgst, igst, total, created_by,
                        created_at)
                    values (?, 'INVOICE', ?, '26-27', current_date, ?, ?, ?, 'Marunthagam', 'Chennai', '33ABCDE1234F1Z5',
                        'Test buyer', 'Chennai', '33', 'Tamil Nadu', 'License', '997331', 18, 1000, 90, 90, 0, 1180, ?, now())""",
                    invoice, "T/" + suffix, license, owner.tenantId(), UUID.randomUUID(), UUID.randomUUID());
            return null;
        });
        return invoice;
    }

    private static <T> T asSystem(java.util.function.Supplier<T> work) {
        return TenantContext.callAsSystem(work);
    }

    private static HttpServer provider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/payment_links", exchange -> {
                String[] parts = exchange.getRequestURI().getPath().split("/");
                String id;
                if (parts.length == 3) {
                    String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    id = "plink_stub" + CREATED.incrementAndGet() + "_" + System.nanoTime();
                    LINKS.put(id, "created");
                    AMOUNTS.put(id, request.replaceAll("(?s).*\"amount\":(\\d+).*", "$1"));
                } else {
                    id = parts[3];
                    if (parts.length == 5) {
                        LINKS.put(id, "cancelled");
                    }
                }
                String payments = "paid".equals(LINKS.get(id)) ? "[{\"payment_id\":\"pay_" + id + "\",\"amount\":"
                        + AMOUNTS.get(id) + ",\"status\":\"captured\",\"created_at\":1700000000}]" : "null";
                byte[] out = ("{\"id\":\"" + id + "\",\"short_url\":\"https://rzp.io/i/" + id + "\",\"status\":\""
                        + LINKS.get(id) + "\",\"payments\":" + payments + "}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, out.length);
                exchange.getResponseBody().write(out);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
