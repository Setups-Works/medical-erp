package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Quotations (/api/v1/sales/quotations, POS-19): make, read, list, cancel and convert to a POS bill, on PostgreSQL 17. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=pos-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class QuotationIntegrationTest {

    private static final String ITEMS = "/api/v1/pos/items";
    private static final String QUOTE = "/api/v1/pos/quote";
    private static final String BILLS = "/api/v1/pos/bills";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;


    private static final String QT = "/api/v1/sales/quotations";

    @Test
    void aQuotationIsPricedByTheCounterAndConvertsToABill() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "qtowna", "pos-terms");
        Shop shop = shop(owner);
        String body = "{\"customerName\":\"Asha\",\"notes\":\"For the clinic\",\"lines\":[{\"itemId\":\"%s\",\"qty\":\"2\"}]}".formatted(shop.item());
        UUID key = UUID.randomUUID();
        String made = send(owner.bearer(), QT, body, key).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.grandTotal").value("224.00"))
                .andExpect(jsonPath("$.taxable").value("200.00")).andExpect(jsonPath("$.tax").value("24.00")).andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.customerName").value("Asha"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        // A retry returns the first quotation; the stock is not touched.
        send(owner.bearer(), QT, body, key).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        assertThat(one(owner, "select count(*) from quotation", Long.class)).isEqualTo(1);
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("10");
        get(owner.bearer(), QT + "/" + id).andExpect(jsonPath("$.docNo").exists()).andExpect(jsonPath("$.lines[0].gstRate").value("12"));
        get(owner.bearer(), QT + "?status=OPEN").andExpect(jsonPath("$.totalItems").value(1));
        get(owner.bearer(), QT + "?status=CONVERTED").andExpect(jsonPath("$.totalItems").value(0));
        get(owner.bearer(), QT + "?q=asha").andExpect(jsonPath("$.totalItems").value(1));

        // Converting needs an Idempotency-Key and the right version; it posts a real bill and closes the quotation.
        String convertBody = "{\"payments\":[{\"tender\":\"CASH\",\"amount\":\"224\"}]}";
        mvc.perform(post(QT + "/" + id + "/convert").header("Authorization", owner.bearer()).header("If-Match", "\"0\"").contentType("application/json").content(convertBody)).andExpect(status().isBadRequest());
        mvc.perform(post(QT + "/" + id + "/convert").header("Authorization", owner.bearer()).header("If-Match", "\"5\"").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                .content(convertBody)).andExpect(status().isConflict());
        String conv = mvc.perform(post(QT + "/" + id + "/convert").header("Authorization", owner.bearer()).header("If-Match", "\"0\"").header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json").content(convertBody)).andExpect(status().isOk()).andExpect(jsonPath("$.quotation.status").value("CONVERTED")).andExpect(jsonPath("$.priceChanged").value(false))
                .andExpect(jsonPath("$.grandTotal").value("224.00")).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(conv, "$.invoiceNo")).isEqualTo(JsonPath.read(conv, "$.quotation.convertedDocNo"));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("8");
        assertThat(one(owner, "select count(*) from sales_invoice", Long.class)).isEqualTo(1);
        // Converted once only.
        mvc.perform(post(QT + "/" + id + "/convert").header("Authorization", owner.bearer()).header("If-Match", "\"1\"").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                .content(convertBody)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_QUOTATION_NOT_OPEN"));
        mvc.perform(post(QT + "/" + id + "/cancel").header("Authorization", owner.bearer()).header("If-Match", "\"1\"").contentType("application/json").content("{\"reason\":\"Changed mind\"}")).andExpect(status().isConflict());
        assertThat(one(owner, "select count(*) from audit_log where entity_type = 'QUOTATION'", Long.class)).isEqualTo(2);
    }

    /** INV-17: with the setting on, the counter can't sell stock that is reserved; off (the default), it can. */
    @Test
    void aQuotationBeingTypedIsPricedWithoutSavingAnything() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "qtquotea", "pos-terms");
        Shop shop = shop(owner);
        String body = "{\"lines\":[{\"itemId\":\"%s\",\"qty\":\"2\"}]}".formatted(shop.item());
        send(owner.bearer(), QT + "/quote", body, null).andExpect(status().isOk()).andExpect(jsonPath("$.totals.grandTotal").value("224.00")).andExpect(jsonPath("$.lines.length()").value(1));
        assertThat(one(owner, "select count(*) from quotation", Long.class)).isZero();
        send(owner.bearer(), QT + "/quote", "{\"lines\":[]}", null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_QUOTATION_LINES_REQUIRED"));
        // Another business can't price this one's medicine or work in its branch.
        SignedUp other = CrossTenantSupport.signUp(mvc, "qtquoteb", "pos-terms");
        send(other.bearer(), QT + "/quote", body, null).andExpect(status().is4xxClientError());
        send(other.bearer(), QT + "/quote", body.replace("{\"lines\"", "{\"branchId\":\"" + shop.branch() + "\",\"lines\""), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_QUOTATION_BRANCH_INVALID"));
    }

    @Test
    void theCounterCanBeStoppedFromSellingReservedStock() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "qtresv", "pos-terms");
        Shop shop = shop(o);
        // Two batches hold 20 packs of the medicine; 15 are reserved by hand.
        send(o.bearer(), "/api/v1/stock-reservations", "{\"branchId\":\"%s\",\"itemId\":\"%s\",\"qty\":\"15\",\"reference\":\"Phone order\"}".formatted(shop.branch(), shop.item()), null).andExpect(status().isCreated());
        String three = "{\"customerName\":\"Walk in\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"3\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"400\"}]}";
        String two = three.replace("\"qty\":\"3\"", "\"qty\":\"2\"");
        // Off by default: the bill goes through.
        send(o.bearer(), "/api/v1/pos/bills", three, UUID.randomUUID()).andExpect(status().isCreated());
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'stock.reserved_blocks_sale', 'true', now()) on conflict (tenant_id, key) do update set value = 'true'", o.tenantId()));
        // 17 left on hand, 15 reserved: 2 are available, so 3 are refused and 2 are fine.
        send(o.bearer(), "/api/v1/pos/bills", three, UUID.randomUUID()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_POS_STOCK_RESERVED"));
        send(o.bearer(), "/api/v1/pos/quote", "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"3\"") + "]}", null).andExpect(status().isConflict());
        send(o.bearer(), "/api/v1/pos/bills", two, UUID.randomUUID()).andExpect(status().isCreated());
        // Nothing is available now (15 reserved of 15 on hand); releasing the hold frees the stock again.
        send(o.bearer(), "/api/v1/pos/bills", two.replace("\"qty\":\"2\"", "\"qty\":\"1\""), UUID.randomUUID()).andExpect(status().isConflict());
        String hold = JsonPath.read(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/stock-reservations?status=ACTIVE").header("Authorization", o.bearer())).andReturn().getResponse().getContentAsString(), "$.items[0].id");
        mvc.perform(post("/api/v1/stock-reservations/" + hold + "/release").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"reason\":\"Customer cancelled\"}")).andExpect(status().isOk());
        send(o.bearer(), "/api/v1/pos/bills", two, UUID.randomUUID()).andExpect(status().isCreated());
    }

    @Test
    void cancelExpiryRefusalsAndValidation() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "qtownb", "pos-terms");
        Shop shop = shop(owner);
        String line = "{\"itemId\":\"%s\",\"qty\":\"1\"}".formatted(shop.item());
        String id = JsonPath.read(send(owner.bearer(), QT, "{\"lines\":[" + line + "]}", null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        // Cancel: reason needed, version checked; then it is final.
        mvc.perform(post(QT + "/" + id + "/cancel").header("Authorization", owner.bearer()).header("If-Match", "\"0\"").contentType("application/json").content("{\"reason\":\"no\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_QUOTATION_REASON_INVALID"));
        mvc.perform(post(QT + "/" + id + "/cancel").header("Authorization", owner.bearer()).header("If-Match", "\"0\"").contentType("application/json").content("{\"reason\":\"Customer declined\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post(QT + "/" + id + "/convert").header("Authorization", owner.bearer()).header("If-Match", "\"1\"").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                .content("{\"payments\":[]}")).andExpect(status().isConflict());
        // An open quotation past its date shows as EXPIRED and can't be converted.
        String id2 = JsonPath.read(send(owner.bearer(), QT, "{\"lines\":[" + line + "]}", null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update quotation set doc_date = current_date - 10, valid_until = current_date - 3 where id = ?::uuid", id2));
        get(owner.bearer(), QT + "?status=EXPIRED").andExpect(jsonPath("$.totalItems").value(1));
        get(owner.bearer(), QT + "?status=OPEN").andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(post(QT + "/" + id2 + "/convert").header("Authorization", owner.bearer()).header("If-Match", "\"0\"").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                .content("{\"payments\":[]}")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_QUOTATION_EXPIRED"));
        // Validation.
        send(owner.bearer(), QT, "{\"lines\":[]}", null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_QUOTATION_LINES_REQUIRED"));
        send(owner.bearer(), QT, "{\"validUntil\":\"2020-01-01\",\"lines\":[" + line + "]}", null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_QUOTATION_VALIDITY_INVALID"));
        send(owner.bearer(), QT, "{\"lines\":[{\"itemId\":\"%s\",\"qty\":\"abc\"}]}".formatted(shop.item()), null).andExpect(status().is4xxClientError());
        get(owner.bearer(), QT + "?status=NOPE").andExpect(status().isBadRequest());
        get(owner.bearer(), QT + "?q=a").andExpect(status().isBadRequest());
    }

    @Test
    void anotherBusinessAndTheWrongRolesSeeNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "qtownc", "pos-terms");
        Shop shop = shop(owner);
        String id = JsonPath.read(send(owner.bearer(), QT, "{\"lines\":[{\"itemId\":\"%s\",\"qty\":\"1\"}]}".formatted(shop.item()), null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        SignedUp other = CrossTenantSupport.signUp(mvc, "qtownd", "pos-terms");
        get(other.bearer(), QT).andExpect(jsonPath("$.totalItems").value(0));
        get(other.bearer(), QT + "/" + id).andExpect(status().isNotFound());
        mvc.perform(post(QT + "/" + id + "/cancel").header("Authorization", other.bearer()).header("If-Match", "\"0\"").contentType("application/json").content("{\"reason\":\"Not yours\"}")).andExpect(status().isNotFound());
        send(other.bearer(), QT, "{\"lines\":[{\"itemId\":\"%s\",\"qty\":\"1\"}]}".formatted(shop.item()), null).andExpect(status().is4xxClientError());
        String viewer = staff(owner, "ACCOUNTANT");
        get(viewer, QT).andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(QT)).andExpect(status().isUnauthorized());
    }

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }
    private void refused(SignedUp who, String body, String code) throws Exception {
        send(who.bearer(), BILLS, body, UUID.randomUUID()).andExpect(jsonPath("$.code").value(code));
    }

    private ResultActions get(String bearer, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)
                .header("Authorization", bearer));
    }

    private ResultActions send(String bearer, String url, String body, UUID key) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (key != null) {
            req.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(req);
    }

    private static String line(UUID batch, Shop shop, String rest) {
        return "{\"itemId\":\"" + shop.item() + "\",\"batchId\":\"" + batch + "\"," + rest + "}";
    }

    private <T> T one(SignedUp who, String sql, Class<T> type) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, type));
    }

    private BigDecimal onHand(SignedUp who, UUID batch) {
        return one(who, "select qty from stock_balance where batch_id = '" + batch + "'", BigDecimal.class);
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
        send(who.bearer(), "/api/v1/number-series", "{\"branchId\":\"" + shop.branch() + "\",\"docType\":\"INV\","
                + "\"fyId\":\"" + shop.fy() + "\",\"prefix\":\"INV\",\"padding\":6}", null)
                .andExpect(status().isCreated());
        send(who.bearer(), "/api/v1/number-series", "{\"branchId\":\"" + shop.branch() + "\",\"docType\":\"QT\","
                + "\"fyId\":\"" + shop.fy() + "\",\"prefix\":\"QT\",\"padding\":6}", null)
                .andExpect(status().isCreated());
        return shop;
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
