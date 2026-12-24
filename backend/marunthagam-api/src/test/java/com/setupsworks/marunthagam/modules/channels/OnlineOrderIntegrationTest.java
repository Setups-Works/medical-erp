package com.setupsworks.marunthagam.modules.channels;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.FakeGsp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Online orders (OMN-02, OMN-03, OMN-04, INT-06) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=pos-terms",
        "meno.security.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.security.vault.key-id=test",
        "meno.channels.allow-insecure=true"
})
@AutoConfigureMockMvc
class OnlineOrderIntegrationTest {

    private static final String O = "/api/v1/online-orders";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }

    @Test
    void aConnectorOrderBecomesADraftBillAndOtherBusinessesSeeNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "onla", "pos-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "onlb", "pos-terms");
        Shop shop = shop(a);
        String key = apiKey(a, "onlineorders.write", "onlineorders.read");
        String order = "{\"channel\":\"AMAZON\",\"externalRef\":\"AZ-1\",\"customerName\":\"Kavya\",\"customerPhone\":\"9876543210\",\"lines\":[{\"sku\":\"SKU-1\",\"name\":\"Fever tablet\",\"qty\":2}]}";

        send(key, O + "/intake", order, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ONLINE_CHANNEL_OFF"));
        channel(a, "AMAZON", 0, "{\"enabled\":true,\"branchId\":\"%s\",\"rxAlways\":true,\"rulesConfirmed\":false}".formatted(shop.branch()))
                .andExpect(status().isBadRequest());
        channel(a, "AMAZON", 0, "{\"enabled\":true,\"branchId\":\"%s\",\"rxAlways\":true,\"rulesConfirmed\":true}".formatted(shop.branch())).andExpect(status().isOk());
        change(a.bearer(), O + "/channels/AMAZON/items", "{\"itemId\":\"%s\",\"externalSku\":\"SKU-1\"}".formatted(shop.item()), null).andExpect(status().isOk());

        String id = id(send(key, O + "/intake", order, null).andExpect(status().isCreated()));
        send(key, O + "/intake", order, null).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        read(key, O + "/intake/AZ-1?channel=AMAZON").andExpect(jsonPath("$.status").value("NEW"));
        read(key, O).andExpect(status().isForbidden());
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject("select count(*) from online_order where encode(details_cipher, 'escape') like '%Kavya%'", Long.class))).isZero();

        // The listed code matched the medicine; accepting holds a bill at the counter.
        read(a.bearer(), O + "/" + id).andExpect(jsonPath("$.lines[0].itemId").value(shop.item().toString())).andExpect(jsonPath("$.order.customerName").value("Kavya"));
        action(a.bearer(), O + "/" + id + "/accept", "{}", 0).andExpect(status().isOk()).andExpect(jsonPath("$.order.status").value("ACCEPTED")).andExpect(jsonPath("$.heldBillId").isNotEmpty());
        read(a.bearer(), "/api/v1/sales/held-bills").andExpect(jsonPath("$.items.length()").value(1));
        action(a.bearer(), O + "/" + id + "/accept", "{}", 1).andExpect(status().isConflict());
        action(a.bearer(), O + "/" + id + "/status", "{\"status\":\"DISPATCHED\"}", 1).andExpect(jsonPath("$.code").value("ONLINE_STEP_INVALID"));
        action(a.bearer(), O + "/" + id + "/status", "{\"status\":\"CANCELLED\"}", 1).andExpect(status().isOk());
        read(a.bearer(), "/api/v1/sales/held-bills").andExpect(jsonPath("$.items").isEmpty());

        // Stock for the channel: two batches of 10 strips, nothing claimed now.
        read(key, O + "/stock-feed?channel=AMAZON").andExpect(jsonPath("$.items[0].sku").value("SKU-1")).andExpect(jsonPath("$.items[0].available").value(20));
        try (FakeGsp market = new FakeGsp()) {
            channel(a, "AMAZON", 0, "{\"enabled\":true,\"branchId\":\"%s\",\"rxAlways\":true,\"rulesConfirmed\":true,\"stockFeedUrl\":\"%s\",\"authHeader\":\"X-Api-Key\",\"key\":\"m-key\"}"
                    .formatted(shop.branch(), market.url("/stock"))).andExpect(status().isOk());
            send(a.bearer(), O + "/channels/AMAZON/push-stock", "{}", null).andExpect(status().isOk());
            assertThat(market.keys).containsExactly("m-key");
            assertThat(market.bodies.getFirst()).contains("SKU-1");
            market.answer(500, "{}");
            send(a.bearer(), O + "/channels/AMAZON/push-stock", "{}", null).andExpect(jsonPath("$.items[?(@.code=='AMAZON')].lastError").value("The channel answered 500."));
        }

        read(b.bearer(), O).andExpect(jsonPath("$.items").isEmpty());
        read(b.bearer(), O + "/" + id).andExpect(status().isNotFound());
        read(b.bearer(), O + "/" + id + "/prescription").andExpect(status().isNotFound());
        action(b.bearer(), O + "/" + id + "/reject", "{\"reason\":\"x\"}", 2).andExpect(status().isNotFound());
        read(b.bearer(), O + "/channels/AMAZON/items").andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void aCustomerOrdersWithAPrescriptionFollowsAndCancels() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "onlapp", "pos-terms");
        Shop shop = shop(a);
        String saved = body(channel(a, "CUSTOMER_APP", 0, "{\"enabled\":true,\"branchId\":\"%s\",\"rxAlways\":true,\"rulesConfirmed\":true}".formatted(shop.branch()))
                .andExpect(status().isOk()));
        String shopKey = JsonPath.<java.util.List<String>>read(saved, "$.items[?(@.code=='CUSTOMER_APP')].shopKey").getFirst();
        String base = "/api/v1/public/shop/" + shopKey;

        mvc.perform(get(base)).andExpect(status().isOk()).andExpect(jsonPath("$.branch").value("Main shop"));
        mvc.perform(get("/api/v1/public/shop/nope")).andExpect(status().isNotFound());
        mvc.perform(get(base + "/items").param("q", "Fever")).andExpect(jsonPath("$[0].available").value(true));
        UUID ref = UUID.randomUUID();
        String json = "{\"ref\":\"%s\",\"name\":\"Arun\",\"phone\":\"9876543210\",\"lines\":[{\"itemId\":\"%s\",\"qty\":1}]}".formatted(ref, shop.item());
        var order = new MockMultipartFile("order", "", "application/json", json.getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart(base + "/orders").file(order)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ONLINE_PRESCRIPTION_NEEDED"));
        var rx = new MockMultipartFile("prescription", "rx.pdf", "application/pdf", "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart(base + "/orders").file(order).file(rx)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEW"));
        mvc.perform(multipart(base + "/orders").file(order).file(rx)).andExpect(status().isOk());
        read(a.bearer(), O).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].hasPrescription").value(true));
        String id = JsonPath.read(body(read(a.bearer(), O)), "$.items[0].id");
        read(a.bearer(), O + "/" + id + "/prescription").andExpect(status().isOk());
        mvc.perform(get(base + "/orders/" + ref)).andExpect(jsonPath("$.canCancel").value(true));
        mvc.perform(get(base + "/orders/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(post(base + "/orders/" + ref + "/cancel")).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post(base + "/orders/" + ref + "/cancel")).andExpect(status().isConflict());
    }

    @Test
    void aWhatsAppMessageLandsAsAnOrderToMatchAndReject() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "onlwa", "pos-terms");
        Shop shop = shop(a);
        channel(a, "WHATSAPP", 0, "{\"enabled\":true,\"branchId\":\"%s\",\"rxAlways\":true,\"rulesConfirmed\":true}".formatted(shop.branch())).andExpect(status().isOk());
        String connection = body(change(a.bearer(), "/api/v1/whatsapp-connection",
                "{\"phoneNumberId\":\"123456\",\"language\":\"en\",\"accessToken\":\"token-value\",\"appSecret\":\"app-secret-value\",\"verifyToken\":\"verify-token-value\",\"enabled\":true}", null)
                .andExpect(status().isOk()));
        String path = JsonPath.read(connection, "$.webhookPath");

        whatsapp(path, "wamid.1", "Fever tablet 2 strips");
        whatsapp(path, "wamid.1", "Fever tablet 2 strips");
        whatsapp(path, "wamid.2", "and one more thing");
        read(a.bearer(), O).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].lines").value(2));
        String id = JsonPath.read(body(read(a.bearer(), O)), "$.items[0].id");
        action(a.bearer(), O + "/" + id + "/accept", "{}", 1).andExpect(jsonPath("$.code").value("ONLINE_LINES_UNMATCHED"));
        read(a.bearer(), O + "/" + id + "/prescription").andExpect(jsonPath("$.code").value("ONLINE_NO_PRESCRIPTION"));
        change(a.bearer(), O + "/" + id + "/lines", "{\"lines\":[{\"text\":\"Fever tablet\",\"itemId\":\"%s\",\"qty\":2}]}".formatted(shop.item()), 1).andExpect(status().isOk());
        change(a.bearer(), O + "/" + id + "/lines", "{\"lines\":[{\"text\":\"x\",\"itemId\":\"%s\",\"qty\":2}]}".formatted(UUID.randomUUID()), 2).andExpect(jsonPath("$.code").value("ONLINE_ITEM_UNKNOWN"));
        action(a.bearer(), O + "/" + id + "/reject", "{\"reason\":\"Out of stock\"}", 2).andExpect(jsonPath("$.order.status").value("REJECTED"));
    }

    private void whatsapp(String path, String messageId, String text) throws Exception {
        String payload = "{\"entry\":[{\"changes\":[{\"value\":{\"contacts\":[{\"profile\":{\"name\":\"Meena\"}}],\"messages\":[{\"id\":\"%s\",\"from\":\"919800000000\",\"type\":\"text\",\"text\":{\"body\":\"%s\"}}]}}]}]}"
                .formatted(messageId, text);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("app-secret-value".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(payload)
                .header("X-Hub-Signature-256", "sha256=" + HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))))).andExpect(status().isOk());
    }

    private ResultActions channel(SignedUp who, String code, int version, String body) throws Exception {
        String current = body(read(who.bearer(), O + "/channels"));
        int saved = JsonPath.<java.util.List<Integer>>read(current, "$.items[?(@.code=='" + code + "')].version").getFirst();
        return change(who.bearer(), O + "/channels/" + code, body, saved);
    }

    private ResultActions change(String bearer, String url, String body, Integer version) throws Exception {
        var req = put(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (version != null) {
            req.header("If-Match", "\"" + version + "\"");
        }
        return mvc.perform(req);
    }

    private ResultActions action(String bearer, String url, String body, int version) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer).header("If-Match", "\"" + version + "\""));
    }

    private String apiKey(SignedUp who, String... scopes) throws Exception {
        String made = body(send(who.bearer(), "/api/v1/api-keys", "{\"name\":\"%s\",\"scopes\":[\"%s\"]}".formatted(scopes[0], String.join("\",\"", scopes)), null).andExpect(status().isCreated()));
        String token = mvc.perform(post("/api/v1/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED).param("grant_type", "client_credentials")
                .param("client_id", JsonPath.<String>read(made, "$.key.clientId")).param("client_secret", JsonPath.<String>read(made, "$.secret")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(token, "$.access_token");
    }

    private ResultActions read(String bearer, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer));
    }

    private ResultActions send(String bearer, String url, String body, UUID key) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (key != null) {
            req.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(req);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(body(result), "$.id");
    }

    /** A shop with a number series, a medicine with a rate, and two batches of 10 strips at MRP 112. */
    /** A shop with a number series, a medicine with a rate, and two batches of 10 strips at MRP 112. */
    private Shop shop(SignedUp who) throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate start = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        Shop shop = new Shop(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        UUID company = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    shop.branch(), who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", shop.fy(), who.tenantId(), company, start,
                    start.plusYears(1).minusDays(1), start);
            UUID maker = Uuids.v7();
            jdbc.update("""
                    insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at)
                    values (?, ?, 'Acme Labs', true, now(), now())""", maker, who.tenantId());
            jdbc.update("""
                    insert into item (id, tenant_id, name, composition, manufacturer_id, hsn_code, pack_type,
                                      pack_quantity, pack_label, is_active, created_at, updated_at)
                    values (?, ?, 'Feverfix 500', 'Paracetamol 500 mg', ?, '30049099', 'STRIP', 10, 'Strip of 10',
                            true, now(), now())""", shop.item(), who.tenantId(), maker);
            jdbc.update("""
                    insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                    values (?, ?, ?, '8901234567890', 'EAN13', now(), now())""", Uuids.v7(), who.tenantId(),
                    shop.item());
            for (Object[] b : new Object[][] { { shop.early(), "EARLY", today.plusDays(200) },
                    { shop.late(), "LATE", today.plusDays(500) } }) {
                jdbc.update("""
                        insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status,
                                           created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, 112, 'ACTIVE', now(), now())""", b[0], who.tenantId(),
                        shop.branch(), shop.item(), b[1], b[2]);
                jdbc.update("""
                        insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                        values (?, ?, ?, 10, now(), now())""", b[0], who.tenantId(), shop.branch());
            }
            return null;
        });
        String from = start.toString();
        String rate = JsonPath.read(send(who.bearer(), "/api/v1/tax-rates",
                "{\"rate\":\"12.00\",\"validFrom\":\"" + from + "\"}", null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(who.bearer(), "/api/v1/hsn-rates",
                "{\"hsn\":\"30049099\",\"taxRateId\":\"" + rate + "\",\"validFrom\":\"" + from + "\"}", null)
                .andExpect(status().isCreated());
        send(who.bearer(), "/api/v1/number-series", "{\"branchId\":\"" + shop.branch() + "\",\"docType\":\"INV\","
                + "\"fyId\":\"" + shop.fy() + "\",\"prefix\":\"INV\",\"padding\":6}", null)
                .andExpect(status().isCreated());
        return shop;
    }

}
