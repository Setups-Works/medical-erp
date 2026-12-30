package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.List;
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
 * Counter closing (/api/v1/sales/cash-shifts, POS-14) on PostgreSQL 17: open with a float, bills posted in the shift, close with a denomination count, the variance note, the frozen day-end report, permissions and another tenant. Synthetic data only.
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
class CashShiftIntegrationTest {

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


    private static final String SH = "/api/v1/sales/cash-shifts";

    private String bill(SignedUp o, Shop shop, String payments) throws Exception {
        String body = "{\"customerName\":\"Walk in\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "],\"payments\":" + payments + "}";
        return JsonPath.read(send(o.bearer(), "/api/v1/pos/bills", body, UUID.randomUUID()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static final String CT = "/api/v1/card-terminals";

    private static String machine(String branch, String name, String code) {
        return "{\"branchId\":\"%s\",\"name\":\"%s\",\"provider\":\"Test Bank\",\"terminalCode\":\"%s\",\"active\":true}".formatted(branch, name, code);
    }

    @Test
    void aCardPaymentNamesItsMachineAndTheShiftAddsUpEachOne() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "cardmach", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "cardmachx", "pos-terms");
        Shop shop = shop(o);
        Shop theirs = shop(other);
        String one = send(o.bearer(), CT, machine(shop.branch().toString(), " Front  desk ", "ab12cd34"), null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Front desk")).andExpect(jsonPath("$.terminalCode").value("AB12CD34")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(one, "$.id");
        send(o.bearer(), CT, machine(shop.branch().toString(), "front desk", ""), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_CARD_TERMINAL_TAKEN")).andExpect(jsonPath("$.field").value("name"));
        send(o.bearer(), CT, machine(shop.branch().toString(), "Second", "AB12CD34"), null).andExpect(status().isConflict()).andExpect(jsonPath("$.field").value("terminalCode"));
        // A card number never fits.
        send(o.bearer(), CT, machine(shop.branch().toString(), "Second", "4111111111111111"), null).andExpect(status().isBadRequest());
        send(o.bearer(), CT, machine(theirs.branch().toString(), "Second", ""), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("branchId"));

        // Another business: not in its list, not changeable, not usable on its bill.
        get(other.bearer(), CT).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(put(CT + "/" + id).header("Authorization", other.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(machine(theirs.branch().toString(), "Mine", ""))).andExpect(status().isNotFound());
        String card = "[{\"tender\":\"%s\",\"amount\":\"224\",\"terminalId\":\"" + id + "\"}]";
        String theirBill = "{\"customerName\":\"Walk in\",\"lines\":[" + line(theirs.early(), theirs, "\"qty\":\"2\"") + "],\"payments\":" + card.formatted("CARD") + "}";
        send(other.bearer(), "/api/v1/pos/bills", theirBill, UUID.randomUUID()).andExpect(jsonPath("$.code").value("SALES_POS_TERMINAL_INVALID"));
        String upiBill = "{\"customerName\":\"Walk in\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "],\"payments\":" + card.formatted("UPI") + "}";
        send(o.bearer(), "/api/v1/pos/bills", upiBill, UUID.randomUUID()).andExpect(jsonPath("$.code").value("SALES_POS_TERMINAL_INVALID"));

        get(o.bearer(), "/api/v1/pos/options").andExpect(jsonPath("$.cardTerminals[0].id").value(id));
        String shift = JsonPath.read(send(o.bearer(), SH, "{\"branchId\":\"%s\",\"openingFloat\":\"0\"}".formatted(shop.branch()), UUID.randomUUID()).andReturn().getResponse().getContentAsString(), "$.id");
        bill(o, shop, card.formatted("CARD"));
        bill(o, shop, "[{\"tender\":\"CARD\",\"amount\":\"100\"},{\"tender\":\"CASH\",\"amount\":\"124\"}]");
        get(o.bearer(), SH + "/" + shift).andExpect(jsonPath("$.cardMachines.length()").value(2)).andExpect(jsonPath("$.cardMachines[0].name").value("Front desk"))
                .andExpect(jsonPath("$.cardMachines[0].amount").value("224.00")).andExpect(jsonPath("$.cardMachines[1].amount").value("100.00"));

        // Switched off: gone from the counter, still in the list.
        String off = machine(shop.branch().toString(), "Front desk", "AB12CD34").replace("true", "false");
        mvc.perform(put(CT + "/" + id).header("Authorization", o.bearer()).header("If-Match", "\"4\"").contentType(MediaType.APPLICATION_JSON).content(off)).andExpect(status().isConflict());
        mvc.perform(put(CT + "/" + id).header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(off)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        get(o.bearer(), "/api/v1/pos/options").andExpect(jsonPath("$.cardTerminals.length()").value(0));
        get(o.bearer(), CT).andExpect(jsonPath("$.items[0].active").value(false));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aShiftOpensCountsTheDrawerByDenominationAndFreezesTheDayEndReport() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "shiftowna", "pos-terms");
        Shop shop = shop(o);
        get(o.bearer(), SH + "/options").andExpect(status().isOk()).andExpect(jsonPath("$.denominations[0].value").value(2000)).andExpect(jsonPath("$.denominations.length()").value(10));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(SH + "/current?branchId=" + shop.branch()).header("Authorization", o.bearer())).andExpect(status().isNoContent());
        // A bill before the shift is not in it.
        bill(o, shop, "[{\"tender\":\"CASH\",\"amount\":\"224\"}]");

        UUID key = UUID.randomUUID();
        String opened = send(o.bearer(), SH, "{\"branchId\":\"%s\",\"openingFloat\":\"1000\"}".formatted(shop.branch()), key).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.bills").value(0)).andExpect(jsonPath("$.expectedCash").value("1000.00")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(opened, "$.id");
        send(o.bearer(), SH, "{\"branchId\":\"%s\",\"openingFloat\":\"1000\"}".formatted(shop.branch()), key).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        send(o.bearer(), SH, "{\"branchId\":\"%s\",\"openingFloat\":\"5\"}".formatted(shop.branch()), UUID.randomUUID()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_SHIFT_ALREADY_OPEN"));
        assertThat(one(o, "select count(*) from cash_shift", Long.class)).isEqualTo(1);

        // Two bills in the shift: all cash (224, change given) and 100 by UPI + 124 cash. Cash kept = 224 + 124 = 348.
        bill(o, shop, "[{\"tender\":\"CASH\",\"amount\":\"300\"}]");
        bill(o, shop, "[{\"tender\":\"UPI\",\"amount\":\"100\"},{\"tender\":\"CASH\",\"amount\":\"124\"}]");
        get(o.bearer(), SH + "/" + id).andExpect(jsonPath("$.live").value(true)).andExpect(jsonPath("$.bills").value(2)).andExpect(jsonPath("$.salesTotal").value("448.00")).andExpect(jsonPath("$.cashSales").value("348.00"))
                .andExpect(jsonPath("$.expectedCash").value("1348.00")).andExpect(jsonPath("$.tenders[?(@.tender=='UPI')].amount").value("100.00"));
        // A posted credit note settled as REFUND is cash paid out: 48.00 less expected cash (a note adjusted against outstanding is not).
        for (String[] n : new String[][] { { "REFUND", "48.00", "CN/1" }, { "ADJUST_OUTSTANDING", "30.00", "CN/2" } }) {
            TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("""
                    insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, settle_mode, status, taxable_total, grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, current_date, ?, 'POSTED', ?::numeric, ?::numeric, now(), now(), now())""", UUID.randomUUID(), o.tenantId(), shop.branch(), shop.fy(), n[2], n[0], n[1], n[1]));
        }
        get(o.bearer(), SH + "/" + id).andExpect(jsonPath("$.cashRefunds").value("48.00")).andExpect(jsonPath("$.expectedCash").value("1300.00"));

        // Closing: validation first.
        String close = SH + "/" + id + "/close";
        String ok = "{\"counts\":[{\"denomination\":500,\"count\":2},{\"denomination\":100,\"count\":3},{\"denomination\":50,\"count\":1}]%s}";
        mvc.perform(post(close).header("Authorization", o.bearer()).contentType(MediaType.APPLICATION_JSON).content(ok.formatted(""))).andExpect(status().isPreconditionRequired());
        mvc.perform(post(close).header("Authorization", o.bearer()).header("If-Match", "\"7\"").contentType(MediaType.APPLICATION_JSON).content(ok.formatted(""))).andExpect(status().isConflict());
        mvc.perform(post(close).header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"counts\":[{\"denomination\":7,\"count\":1}]}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_SHIFT_DENOMINATION_INVALID"));
        mvc.perform(post(close).header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"counts\":[{\"denomination\":500,\"count\":-1}]}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_SHIFT_COUNT_INVALID"));
        mvc.perform(post(close).header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"counts\":[{\"denomination\":500,\"count\":1},{\"denomination\":500,\"count\":1}]}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_SHIFT_DENOMINATION_DUPLICATE"));
        // Counted 1350 against 1300: a difference of 50 needs a note.
        mvc.perform(post(close).header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(ok.formatted(""))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_SHIFT_VARIANCE_NOTE_REQUIRED"));
        assertThat(one(o, "select count(*) from cash_shift where status = 'CLOSED'", Long.class)).isEqualTo(0);
        String closed = mvc.perform(post(close).header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(ok.formatted(",\"note\":\"Fifty rupees over, a float top-up left in the till\"")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED")).andExpect(jsonPath("$.live").value(false)).andExpect(jsonPath("$.countedCash").value("1350.00")).andExpect(jsonPath("$.expectedCash").value("1300.00")).andExpect(jsonPath("$.cashRefunds").value("48.00"))
                .andExpect(jsonPath("$.variance").value("50.00")).andExpect(jsonPath("$.counts.length()").value(3)).andExpect(jsonPath("$.counts[0].denomination").value(500)).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(closed, "$.closeNote")).startsWith("Fifty rupees over");
        // The counter transactions of the shift: the two bills inside it, newest first, with the cash each kept.
        String tx = get(o.bearer(), SH + "/" + id + "/transactions").andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(tx, "$.items[*].cash")).containsExactly("124.00", "224.00");
        assertThat((List<String>) JsonPath.read(tx, "$.items[*].total")).containsExactly("224.00", "224.00");
        // Closed: final, and a later bill does not change the frozen report.
        bill(o, shop, "[{\"tender\":\"CASH\",\"amount\":\"224\"}]");
        get(o.bearer(), SH + "/" + id).andExpect(jsonPath("$.bills").value(2)).andExpect(jsonPath("$.expectedCash").value("1300.00"));
        mvc.perform(post(close).header("Authorization", o.bearer()).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content(ok.formatted(""))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_SHIFT_NOT_OPEN"));
        get(o.bearer(), SH + "?status=CLOSED").andExpect(jsonPath("$.totalItems").value(1));
        get(o.bearer(), SH + "?status=OPEN").andExpect(jsonPath("$.totalItems").value(0));
        get(o.bearer(), SH + "?status=NOPE").andExpect(status().isBadRequest());
        assertThat(one(o, "select count(*) from audit_log where entity_type = 'CASH_SHIFT'", Long.class)).isEqualTo(2);
        // A float must be a sensible amount; a balanced drawer needs no note.
        send(o.bearer(), SH, "{\"branchId\":\"%s\",\"openingFloat\":\"-5\"}".formatted(shop.branch()), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_SHIFT_FLOAT_INVALID"));
        String second = JsonPath.read(send(o.bearer(), SH, "{\"branchId\":\"%s\",\"openingFloat\":\"0\"}".formatted(shop.branch()), null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(post(SH + "/" + second + "/close").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"counts\":[]}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.variance").value("0.00"));
    }

    @Test
    void anotherBusinessAndTheWrongRolesSeeNothing() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "shiftownb", "pos-terms");
        Shop shop = shop(o);
        String id = JsonPath.read(send(o.bearer(), SH, "{\"branchId\":\"%s\",\"openingFloat\":\"100\"}".formatted(shop.branch()), null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        SignedUp other = CrossTenantSupport.signUp(mvc, "shiftownc", "pos-terms");
        get(other.bearer(), SH).andExpect(jsonPath("$.totalItems").value(0));
        get(other.bearer(), SH + "/" + id).andExpect(status().isNotFound());
        mvc.perform(post(SH + "/" + id + "/close").header("Authorization", other.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"counts\":[]}")).andExpect(status().isNotFound());
        send(other.bearer(), SH, "{\"branchId\":\"%s\",\"openingFloat\":\"1\"}".formatted(shop.branch()), null).andExpect(status().is4xxClientError());
        get(other.bearer(), SH + "/" + id + "/transactions").andExpect(status().isNotFound());
        // The accountant may look (the cash register page) but not open or close.
        String viewer = staff(o, "ACCOUNTANT");
        get(viewer, SH).andExpect(status().isOk());
        get(viewer, SH + "/" + id + "/transactions").andExpect(status().isNotFound()); // this accountant works at no branch
        mvc.perform(post(SH).header("Authorization", viewer).contentType(MediaType.APPLICATION_JSON).content("{\"branchId\":\"%s\",\"openingFloat\":\"1\"}".formatted(shop.branch()))).andExpect(status().isForbidden());
        String operator = staff(o, "PHARMACIST");
        get(operator, SH).andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(SH)).andExpect(status().isUnauthorized());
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
