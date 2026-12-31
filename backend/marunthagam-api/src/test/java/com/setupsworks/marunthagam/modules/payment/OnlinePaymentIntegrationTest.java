package com.setupsworks.marunthagam.modules.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.CreditNoteCancelled;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** POS-08 after the counter: the webhook, the link to the bill, and refunds, against a stand-in for Razorpay. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=op-terms", "meno.rate-limit.enabled=false",
        "meno.security.vault.wrapping-keyring=k1:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "meno.security.vault.key-id=k1" })
@AutoConfigureMockMvc
class OnlinePaymentIntegrationTest {

    private static final String PATH = "/api/v1/online-payments";
    /** Link id to its state at the stand-in; refund key to its JSON. */
    private static final Map<String, String> LINKS = new ConcurrentHashMap<>();
    private static final Map<String, String> REFUNDS = new ConcurrentHashMap<>();
    private static final AtomicInteger MADE = new AtomicInteger();
    private static final AtomicInteger REFUND_CALLS = new AtomicInteger();
    /** What a new refund answers: a state, or "refuse", or "lost" (made, but the answer never arrives). */
    private static volatile String refundAnswer = "pending";
    private static volatile boolean readable = true;
    private static final HttpServer PROVIDER = provider();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate tx;

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }

    @DynamicPropertySource
    static void stub(DynamicPropertyRegistry registry) {
        registry.add("meno.payment.gateway.api-url", () -> "http://127.0.0.1:" + PROVIDER.getAddress().getPort() + "/v1");
    }

    @AfterAll
    static void stop() {
        PROVIDER.stop(0);
    }

    @Test
    void aSignedMessageSettlesARequestOnceAndAForgedOneDoesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "opa", "op-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "opb", "op-terms");
        Shop shop = shop(a);
        send(a.bearer(), "/api/v1/payment-gateway/webhook", "{}", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_GATEWAY_NOT_CONNECTED"));
        connect(a);
        connect(b);
        String made = send(a.bearer(), "/api/v1/payment-gateway/webhook", "{}", null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String path = JsonPath.read(made, "$.path");
        String secret = JsonPath.read(made, "$.secret");
        String theirs = send(b.bearer(), "/api/v1/payment-gateway/webhook", "{}", null).andReturn().getResponse().getContentAsString();
        get(a.bearer(), "/api/v1/payment-gateway").andExpect(jsonPath("$.webhookPath").value(path))
                .andExpect(jsonPath("$.webhookLastAt").doesNotExist()).andExpect(jsonPath("$.secret").doesNotExist());
        assertThat(one(a, "select count(*) from payment_gateway_webhook where position(convert_to('" + secret
                + "', 'UTF8') in secret_ciphertext) > 0", Long.class)).isZero();

        String id = ask(a, shop, "224");
        String link = one(a, "select provider_link_id from payment_gateway_request where id = '" + id + "'", String.class);
        LINKS.put(link, "paid");
        String body = "{\"event\":\"payment_link.paid\",\"payload\":{\"payment_link\":{\"entity\":{\"id\":\"" + link + "\"}}}}";
        hook(path, body, "00").andExpect(status().isUnauthorized());
        hook(path, body, null).andExpect(status().isUnauthorized());
        hook(path, body, sign(JsonPath.read(theirs, "$.secret"), body)).andExpect(status().isUnauthorized());
        hook("/api/v1/public/payment-gateway/" + UUID.randomUUID() + "/webhook", body, sign(secret, body)).andExpect(status().isUnauthorized());
        assertThat(state(a, id)).isEqualTo("WAITING");
        // Another business's own good signature can't reach this one's request.
        hook(JsonPath.read(theirs, "$.path"), body, sign(JsonPath.read(theirs, "$.secret"), body)).andExpect(status().isNoContent());
        assertThat(state(a, id)).isEqualTo("WAITING");

        for (int i = 0; i < 2; i++) {
            hook(path, body, sign(secret, body)).andExpect(status().isNoContent());
        }
        send(a.bearer(), "/api/v1/counter-payments/" + id + "/check", "", null).andExpect(jsonPath("$.status").value("PAID"));
        assertThat(state(a, id)).isEqualTo("PAID");
        assertThat(one(a, "select version from payment_gateway_request where id = '" + id + "'", Long.class)).isEqualTo(2);
        assertThat(one(a, "select count(*) from audit_log where entity_id = '" + id + "' and summary like 'Razorpay confirmed%'", Long.class)).isOne();
        get(a.bearer(), "/api/v1/payment-gateway").andExpect(jsonPath("$.webhookLastAt").exists());

        // Unknown things are accepted, or Razorpay would switch the webhook off. A new secret ends the old one.
        String other = "{\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_x\"}}}}";
        hook(path, other, sign(secret, other)).andExpect(status().isNoContent());
        hook(path, "not json", sign(secret, "not json")).andExpect(status().isBadRequest());
        send(a.bearer(), "/api/v1/payment-gateway/webhook", "{}", null).andExpect(status().isOk()).andExpect(jsonPath("$.path").value(path));
        hook(path, body, sign(secret, body)).andExpect(status().isUnauthorized());
    }

    @Test
    void lateMoneyIsKeptAndAPaymentPaysOneBillOnly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "opc", "op-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "opd", "op-terms");
        Shop shop = shop(a);
        connect(a);
        String id = ask(a, shop, "224");
        send(a.bearer(), "/api/v1/counter-payments/" + id + "/cancel", "", null).andExpect(jsonPath("$.status").value("CANCELLED"));
        LINKS.put(link(a, id), "paid");
        String pay = JsonPath.read(send(a.bearer(), PATH + "/" + id + "/check", "", null).andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.refundable").value("224.00")).andReturn().getResponse().getContentAsString(), "$.paymentId");
        get(a.bearer(), PATH + "?show=UNBILLED").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"));

        String invoice = bill(a, shop, upi("224", pay)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        get(a.bearer(), PATH + "/" + id).andExpect(jsonPath("$.invoiceId").value((String) JsonPath.read(invoice, "$.id")))
                .andExpect(jsonPath("$.billed").value("224.00")).andExpect(jsonPath("$.refundable").value("0.00"));
        get(a.bearer(), PATH + "?show=UNBILLED").andExpect(jsonPath("$.totalItems").value(0));
        // The same money can't pay a second bill, and nothing of that bill is left behind.
        long bills = one(a, "select count(*) from sales_invoice", Long.class);
        bill(a, shop, upi("224", pay)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_REQUEST_ALREADY_USED"));
        assertThat(one(a, "select count(*) from sales_invoice", Long.class)).isEqualTo(bills);

        // Part of a split bill: only what was paid online may be noted against it.
        String part = paid(a, shop, "100");
        String partPay = payment(a, part);
        bill(a, shop, "[{\"tender\":\"UPI\",\"amount\":\"124\",\"reference\":\"" + partPay + "\"},{\"tender\":\"CASH\",\"amount\":\"100\"}]")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_REQUEST_TOO_SMALL"));
        bill(a, shop, "[{\"tender\":\"UPI\",\"amount\":\"100\",\"reference\":\"" + partPay + "\"},{\"tender\":\"CASH\",\"amount\":\"124\"}]")
                .andExpect(status().isCreated());
        get(a.bearer(), PATH + "/" + part).andExpect(jsonPath("$.billed").value("100.00"));

        // The bill came first, with the payment id typed by hand: the message links it afterwards.
        String late = ask(a, shop, "224");
        bill(a, shop, upi("224", "pay_" + link(a, late))).andExpect(status().isCreated());
        LINKS.put(link(a, late), "paid");
        send(a.bearer(), PATH + "/" + late + "/check", "", null).andExpect(jsonPath("$.billed").value("224.00"));

        get(b.bearer(), PATH + "/" + id).andExpect(status().isNotFound());
        send(b.bearer(), PATH + "/" + id + "/check", "", null).andExpect(status().isNotFound());
        send(b.bearer(), PATH + "/" + id + "/refunds", refund("1", null), UUID.randomUUID()).andExpect(status().isNotFound());
        get(b.bearer(), PATH).andExpect(jsonPath("$.totalItems").value(0));
        get(a.bearer(), PATH + "?show=NOPE").andExpect(status().isBadRequest());
        get(a.bearer(), PATH + "?from=2026-12-02&to=2026-12-01").andExpect(status().isUnprocessableEntity());
    }

    @Test
    void unbilledMoneyGoesBackOnceHoweverOftenItIsAsked() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ope", "op-terms");
        Shop shop = shop(a);
        connect(a);
        String waiting = ask(a, shop, "50");
        send(a.bearer(), PATH + "/" + waiting + "/refunds", refund("10", null), UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_REQUEST_NOT_PAID"));
        String id = paid(a, shop, "224");
        String refunds = PATH + "/" + id + "/refunds";
        send(a.bearer(), refunds, refund("224.01", null), UUID.randomUUID()).andExpect(jsonPath("$.code").value("PAYMENT_REFUND_TOO_MUCH"));
        send(a.bearer(), refunds, refund("0.50", null), UUID.randomUUID()).andExpect(jsonPath("$.code").value("PAYMENT_REFUND_AMOUNT_TOO_SMALL"));
        send(a.bearer(), refunds, "{\"amount\":\"10\",\"reason\":\" \"}", UUID.randomUUID()).andExpect(status().isBadRequest());
        send(a.bearer(), refunds, refund("10", null), null).andExpect(status().isBadRequest());

        // The answer is lost: it counts as sent, is never sent twice, and the next check finds it.
        refundAnswer = "lost";
        UUID key = UUID.randomUUID();
        int calls = REFUND_CALLS.get();
        try {
            send(a.bearer(), refunds, refund("200", null), key).andExpect(status().isCreated()).andExpect(jsonPath("$.refunds[0].status").value("STARTING"))
                    .andExpect(jsonPath("$.refunded").value("200.00")).andExpect(jsonPath("$.refundable").value("24.00"));
        } finally {
            refundAnswer = "pending";
        }
        send(a.bearer(), refunds, refund("200", null), key).andExpect(status().isCreated()).andExpect(jsonPath("$.refunds.length()").value(1));
        send(a.bearer(), refunds, refund("24", null), key).andExpect(status().isUnprocessableEntity());
        send(a.bearer(), refunds, refund("25", null), UUID.randomUUID()).andExpect(jsonPath("$.code").value("PAYMENT_REFUND_TOO_MUCH"));
        // Not being able to look is not a refusal: it may be paid, so it must not become free to send again.
        readable = false;
        try {
            send(a.bearer(), PATH + "/" + id + "/check", "", null).andExpect(jsonPath("$.refunds[0].status").value("STARTING"));
        } finally {
            readable = true;
        }
        send(a.bearer(), PATH + "/" + id + "/check", "", null).andExpect(jsonPath("$.refunds[0].status").value("PENDING"));
        assertThat(REFUND_CALLS.get()).isEqualTo(calls + 1);
        REFUNDS.replaceAll((k, v) -> v.replace("pending", "processed"));
        send(a.bearer(), PATH + "/" + id + "/check", "", null).andExpect(jsonPath("$.refunds[0].status").value("PROCESSED"));

        // Refused in Razorpay's own words; the money can be tried again.
        refundAnswer = "refuse";
        try {
            send(a.bearer(), refunds, refund("24", null), UUID.randomUUID()).andExpect(jsonPath("$.refunds[1].status").value("FAILED"))
                    .andExpect(jsonPath("$.refunds[1].failure").value("Your account does not have enough balance."))
                    .andExpect(jsonPath("$.refundable").value("24.00"));
        } finally {
            refundAnswer = "pending";
        }
        // Money already sent back can't pay a bill.
        bill(a, shop, upi("224", payment(a, id))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_REQUEST_REFUNDED"));
        // It never was on a bill, so the books know nothing of it.
        assertThat(one(a, "select count(*) from voucher", Long.class)).isZero();
        get(a.bearer(), PATH + "?show=REFUNDED").andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void billedMoneyGoesBackOnlyForAPostedReturnAndNeverLeavesTheDrawer() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "opf", "op-terms");
        Shop shop = shop(a);
        connect(a);
        String hook = send(a.bearer(), "/api/v1/payment-gateway/webhook", "{}", null).andReturn().getResponse().getContentAsString();
        String shift = JsonPath.read(send(a.bearer(), "/api/v1/sales/cash-shifts", "{\"branchId\":\"" + shop.branch() + "\",\"openingFloat\":\"500\"}",
                UUID.randomUUID()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String id = paid(a, shop, "224");
        String invoice = JsonPath.read(bill(a, shop, upi("224", payment(a, id))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String refunds = PATH + "/" + id + "/refunds";
        send(a.bearer(), refunds, refund("112", null), UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_REFUND_NEEDS_RETURN"));
        send(a.bearer(), refunds, refund("112", UUID.randomUUID().toString()), UUID.randomUUID()).andExpect(jsonPath("$.code").value("PAYMENT_REFUND_NOTE_INVALID"));

        UUID line = one(a, "select id from sales_line where invoice_id = '" + invoice + "'", UUID.class);
        String back = JsonPath.read(send(a.bearer(), "/api/v1/sales-returns", "{\"salesInvoiceId\":\"" + invoice
                + "\",\"reasonCode\":\"DAMAGED\",\"lines\":[{\"salesLineId\":\"" + line + "\",\"qty\":\"1\",\"restockState\":\"SALEABLE\"}]}", null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/api/v1/sales-returns/" + back + "/post").header("Authorization", a.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"settleMode\":\"REFUND\"}")).andExpect(status().isOk());
        String drawer = "/api/v1/sales/cash-shifts/" + shift;
        get(a.bearer(), drawer).andExpect(jsonPath("$.cashRefunds").value("112.00")).andExpect(jsonPath("$.expectedCash").value("388.00"));
        String note = JsonPath.read(get(a.bearer(), PATH + "/" + id).andExpect(jsonPath("$.notes[0].left").value("112.00")).andReturn().getResponse().getContentAsString(), "$.notes[0].id");
        send(a.bearer(), refunds, refund("112.01", note), UUID.randomUUID()).andExpect(jsonPath("$.code").value("PAYMENT_REFUND_TOO_MUCH"));

        send(a.bearer(), refunds, refund("112", note), UUID.randomUUID()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.refunds[0].status").value("PENDING")).andExpect(jsonPath("$.notes.length()").value(0));
        get(a.bearer(), drawer).andExpect(jsonPath("$.cashRefunds").value("0.00")).andExpect(jsonPath("$.expectedCash").value("500.00"));
        assertThat(ledgers(a, "ONLINE_REFUND")).containsExactly("CARD_UPI_CLEARING CR 112.00", "CASH DR 112.00");
        send(a.bearer(), refunds, refund("1", note), UUID.randomUUID()).andExpect(jsonPath("$.code").value("PAYMENT_REFUND_TOO_MUCH"));
        // Money already gone: the note can't be cancelled under it.
        UUID noteId = UUID.fromString(note);
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> tx.execute(s -> {
            events.publishEvent(new CreditNoteCancelled(a.tenantId(), shop.branch(), noteId, "CN", LocalDate.now(), false));
            return null;
        }))).hasMessageContaining("already sent back online");

        // Razorpay says it failed after all: books and drawer go back, and it can be sent again.
        REFUNDS.replaceAll((k, v) -> v.replace("pending", "failed"));
        String provider = one(a, "select provider_refund_id from payment_gateway_refund", String.class);
        String body = "{\"event\":\"refund.failed\",\"payload\":{\"refund\":{\"entity\":{\"id\":\"" + provider + "\"}},\"payment\":{\"entity\":{\"id\":\"x\"}}}}";
        for (int i = 0; i < 2; i++) {
            hook(JsonPath.read(hook, "$.path"), body, sign(JsonPath.read(hook, "$.secret"), body)).andExpect(status().isNoContent());
        }
        assertThat(ledgers(a, "ONLINE_REFUND_REVERSAL")).containsExactly("CARD_UPI_CLEARING DR 112.00", "CASH CR 112.00");
        get(a.bearer(), drawer).andExpect(jsonPath("$.expectedCash").value("388.00"));
        get(a.bearer(), PATH + "/" + id).andExpect(jsonPath("$.refunds[0].status").value("FAILED")).andExpect(jsonPath("$.notes[0].left").value("112.00"));
        refundAnswer = "processed";
        try {
            send(a.bearer(), refunds, refund("112", note), UUID.randomUUID()).andExpect(jsonPath("$.refunds[1].status").value("PROCESSED"));
        } finally {
            refundAnswer = "pending";
        }
        assertThat(one(a, "select count(*) from voucher where voucher_type = 'ONLINE_REFUND'", Long.class)).isEqualTo(2);
    }

    /** "ledger side amount" of every line of one voucher type. */
    private List<String> ledgers(SignedUp who, String type) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForList("""
                select l.code || ' ' || e.side || ' ' || e.amount::numeric(18,2)
                  from voucher v join voucher_entry e on e.voucher_id = v.id join ledger_account l on l.id = e.ledger_id
                 where v.voucher_type = ? order by 1""", String.class, type));
    }

    private static String upi(String amount, String reference) {
        return "[{\"tender\":\"UPI\",\"amount\":\"" + amount + "\",\"reference\":\"" + reference + "\"}]";
    }

    private static String refund(String amount, String note) {
        return "{\"amount\":\"" + amount + "\",\"reason\":\"Customer changed their mind\"" + (note == null ? "" : ",\"creditNoteId\":\"" + note + "\"") + "}";
    }

    private ResultActions bill(SignedUp who, Shop shop, String payments) throws Exception {
        return send(who.bearer(), "/api/v1/pos/bills", "{\"customerName\":\"Walk in\",\"lines\":[{\"itemId\":\"" + shop.item() + "\",\"batchId\":\""
                + shop.early() + "\",\"qty\":\"2\"}],\"payments\":" + payments + "}", UUID.randomUUID());
    }

    private String ask(SignedUp who, Shop shop, String amount) throws Exception {
        return JsonPath.read(send(who.bearer(), "/api/v1/counter-payments", "{\"branchId\":\"" + shop.branch() + "\",\"amount\":\"" + amount + "\"}",
                UUID.randomUUID()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String paid(SignedUp who, Shop shop, String amount) throws Exception {
        String id = ask(who, shop, amount);
        LINKS.put(link(who, id), "paid");
        send(who.bearer(), "/api/v1/counter-payments/" + id + "/check", "", null).andExpect(jsonPath("$.status").value("PAID"));
        return id;
    }

    private String link(SignedUp who, String id) {
        return one(who, "select provider_link_id from payment_gateway_request where id = '" + id + "'", String.class);
    }

    private String payment(SignedUp who, String id) {
        return one(who, "select provider_payment_id from payment_gateway_request where id = '" + id + "'", String.class);
    }

    private String state(SignedUp who, String id) {
        return one(who, "select status from payment_gateway_request where id = '" + id + "'", String.class);
    }

    private void connect(SignedUp who) throws Exception {
        mvc.perform(put("/api/v1/payment-gateway").header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"keyId\":\"rzp_test_stub0000\",\"keySecret\":\"stub-secret\",\"enabled\":true}")).andExpect(status().isOk());
    }

    private ResultActions hook(String path, String body, String signature) throws Exception {
        var req = post(path).contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(signature == null ? req : req.header("X-Razorpay-Signature", signature));
    }

    private static String sign(String secret, String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    private ResultActions get(String bearer, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Authorization", bearer));
    }

    private ResultActions send(String bearer, String url, String body, UUID key) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        return mvc.perform(key == null ? req : req.header("Idempotency-Key", key.toString()));
    }

    private <T> T one(SignedUp who, String sql, Class<T> type) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, type));
    }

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
                    values (?, ?, 'REGULAR', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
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
        for (String type : new String[] { "INV", "SR", "CN" }) {
            send(who.bearer(), "/api/v1/number-series", "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":6}"
                    .formatted(shop.branch(), type, shop.fy(), type), null).andExpect(status().isCreated());
        }
        return shop;
    }

    private static void answer(HttpExchange exchange, int code, String body) throws IOException {
        byte[] out = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(code, out.length);
        exchange.getResponseBody().write(out);
        exchange.close();
    }

    private static HttpServer provider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/payment_links", exchange -> {
                exchange.getRequestBody().readAllBytes();
                String[] parts = exchange.getRequestURI().getPath().split("/");
                String id = parts.length > 3 ? parts[3] : "plink_op" + MADE.incrementAndGet();
                LINKS.putIfAbsent(id, "created");
                if (parts.length == 5) {
                    LINKS.replace(id, "created", "cancelled");
                }
                String payments = "paid".equals(LINKS.get(id))
                        ? "[{\"payment_id\":\"pay_" + id + "\",\"status\":\"captured\",\"created_at\":1700000000}]" : "null";
                answer(exchange, 200, "{\"id\":\"" + id + "\",\"short_url\":\"https://rzp.io/i/" + id + "\",\"status\":\"" + LINKS.get(id)
                        + "\",\"payments\":" + payments + "}");
            });
            server.createContext("/v1/payments", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (!readable) {
                    answer(exchange, 400, "{}");
                    return;
                }
                if (exchange.getRequestURI().getPath().endsWith("/refunds")) {
                    answer(exchange, 200, "{\"items\":[" + String.join(",", REFUNDS.values()) + "]}");
                    return;
                }
                REFUND_CALLS.incrementAndGet();
                String key = exchange.getRequestHeaders().getFirst("X-Refund-Idempotency");
                if ("refuse".equals(refundAnswer) || key == null || !body.contains("\"receipt\":\"" + key + "\"")) {
                    answer(exchange, 400, "{\"error\":{\"description\":\"Your account does not have enough balance.\"}}");
                    return;
                }
                boolean lost = "lost".equals(refundAnswer);
                REFUNDS.putIfAbsent(key, "{\"id\":\"rfnd_" + key.replace("-", "") + "\",\"receipt\":\"" + key + "\",\"status\":\"" + (lost ? "pending" : refundAnswer) + "\"}");
                answer(exchange, lost ? 503 : 200, lost ? "{}" : REFUNDS.get(key));
            });
            server.createContext("/v1/refunds", exchange -> {
                String id = exchange.getRequestURI().getPath().replaceAll(".*/", "");
                answer(exchange, 200, REFUNDS.values().stream().filter(r -> r.contains(id)).findFirst().orElse("{}"));
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
