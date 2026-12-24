package com.setupsworks.marunthagam.modules.taxation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * GST rate changes (/gst/rate-changes, GST-15) on PostgreSQL 17: preview with each HSN's status and impact, apply (old
 * rows ended the day before, new rows added, report saved, audited), history, field and rate rules, the frozen record,
 * permission and another tenant. Rates are arbitrary placeholder numbers, not statutory values. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class RateChangeIntegrationTest {

    private static final String CHANGES = "/api/v1/gst/rate-changes";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    private static final LocalDate DAY = TODAY.plusDays(10);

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

    @Test
    void previewApplyAndHistory() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rcowner", "items-terms");
        UUID low = createRate(owner, "5", "2026-01-01");
        UUID high = createRate(owner, "18", "2026-01-01");
        UUID old3004 = createHsn(owner, "3004", low, "2026-01-01");
        createHsn(owner, "3003", high, "2026-01-01");

        // Medicines: two active under 3004 (one with stock and an open order), one inactive (not counted), one under 3003.
        Shop shop = shop(owner);
        UUID tablet = item(owner, "Test Tablet", "30049099", true);
        UUID syrup = item(owner, "Test Syrup", "30041010", true);
        item(owner, "Old Capsule", "30049011", false);
        item(owner, "Test Powder", "3003", true);
        UUID batch = batch(owner, shop, tablet, "TT-1", "2.5");
        balance(owner, shop, batch, "10");
        UUID empty = batch(owner, shop, syrup, "TS-1", "4");
        balance(owner, shop, empty, "0");
        order(owner, shop, tablet, "DRAFT", "PO-1");
        order(owner, shop, syrup, "CANCELLED", "PO-2");

        // Preview: 3004 changes, 3005 is new, 3003 is already at this rate. Nothing is saved.
        String body = change(high, DAY, null, "3004", "3005", "3003");
        call(post(CHANGES + "/preview").contentType(MediaType.APPLICATION_JSON).content(body), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.rate").value("18.00"))
                .andExpect(jsonPath("$.applicable").value(false))
                .andExpect(jsonPath("$.lines[0].hsn").value("3004")).andExpect(jsonPath("$.lines[0].status").value("CHANGE"))
                .andExpect(jsonPath("$.lines[0].oldRate").value("5.00"))
                .andExpect(jsonPath("$.lines[0].medicineCount").value(2)).andExpect(jsonPath("$.lines[0].batchCount").value(1))
                .andExpect(jsonPath("$.lines[0].stockQty").value("10.0000"))
                .andExpect(jsonPath("$.lines[0].stockValue").value("25.0000"))
                .andExpect(jsonPath("$.lines[0].openOrderCount").value(1))
                .andExpect(jsonPath("$.lines[1].status").value("NEW")).andExpect(jsonPath("$.lines[1].oldRate").doesNotExist())
                .andExpect(jsonPath("$.lines[1].medicineCount").value(0))
                .andExpect(jsonPath("$.lines[2].status").value("SAME"))
                .andExpect(jsonPath("$.totals.medicineCount").value(3)).andExpect(jsonPath("$.totals.stockValue").value("25.0000"));
        assertThat(count(owner, "select count(*) from hsn_rate_change")).isZero();

        // Apply refuses while one HSN can't take it, and saves nothing.
        call(post(CHANGES).contentType(MediaType.APPLICATION_JSON).content(body), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TAX_CHANGE_NOT_APPLICABLE"))
                .andExpect(jsonPath("$.hsns[0]").value("3003"));
        assertThat(count(owner, "select count(*) from hsn_tax")).isEqualTo(2);

        // Apply the two that can: 3004's old row ends the day before, both get a new open-ended row.
        String res = call(post(CHANGES).contentType(MediaType.APPLICATION_JSON)
                .content(change(high, DAY, "  As notified  ", "3005", "3004")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.hsnCount").value(2))
                .andExpect(jsonPath("$.notes").value("As notified")).andExpect(jsonPath("$.effectiveFrom").value(DAY.toString()))
                .andExpect(jsonPath("$.lines[0].hsn").value("3004")).andExpect(jsonPath("$.lines[0].status").value("CHANGE"))
                .andExpect(jsonPath("$.lines[0].stockValue").value("25.0000"))
                .andExpect(jsonPath("$.lines[1].hsn").value("3005")).andExpect(jsonPath("$.lines[1].status").value("NEW"))
                .andExpect(jsonPath("$.createdByName").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        UUID changeId = UUID.fromString(JsonPath.read(res, "$.id"));
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select valid_to from hsn_tax where id = ?", LocalDate.class, old3004))).isEqualTo(DAY.minusDays(1));
        assertThat(count(owner, "select count(*) from hsn_tax where valid_from = date '" + DAY
                + "' and valid_to is null and tax_rate_id = '" + high + "'")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from hsn_rate_change_line")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'GST_RATE_CHANGE' and entity_id = '"
                + changeId + "'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'HSN_TAX' and summary like '%(GST rate change)'"))
                .isEqualTo(3);

        // A replay finds them at the new rate (later rows start on the date): refused, nothing doubled.
        call(post(CHANGES).contentType(MediaType.APPLICATION_JSON).content(change(high, DAY, null, "3005", "3004")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TAX_CHANGE_NOT_APPLICABLE"));
        // An earlier date sees the new rows as later rates.
        call(post(CHANGES + "/preview").contentType(MediaType.APPLICATION_JSON)
                .content(change(low, DAY.minusDays(3), null, "3004")), owner)
                .andExpect(jsonPath("$.lines[0].status").value("LATER_RATE"));

        // History and detail.
        call(get(CHANGES), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(changeId.toString()))
                .andExpect(jsonPath("$.items[0].rate").value("18.00")).andExpect(jsonPath("$.items[0].hsnCount").value(2));
        call(get(CHANGES + "?hsn=3004"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(CHANGES + "?hsn=9999"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(CHANGES + "?hsn=3"), owner).andExpect(status().isBadRequest());
        call(get(CHANGES + "/" + changeId), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.totals.openOrderCount").value(1));
        call(get(CHANGES + "/" + Uuids.v7()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_CHANGE_NOT_FOUND"));
    }

    @Test
    void fieldAndRateRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rcrules", "items-terms");
        UUID rate = createRate(owner, "5", "2026-01-01");
        UUID ended = createRate(owner, "12", "2026-01-01");
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/tax-rates/" + ended)
                .header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"validTo\":\"" + TODAY + "\"}"), owner).andExpect(status().isOk());
        String preview = CHANGES + "/preview";

        postJson(owner, preview, change(rate, TODAY.minusDays(1), null, "3004")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_CHANGE_DATE_PAST"));
        postJson(owner, preview, change(rate, TODAY, null, "3004")).andExpect(status().isOk());
        postJson(owner, preview, change(rate, DAY, null, "3004", " 3004 ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_CHANGE_HSN_DUPLICATE"));
        postJson(owner, preview, change(rate, DAY, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].message").value("Choose 1 to 200 HSN codes."));
        postJson(owner, preview, change(rate, DAY, null, "300")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("Enter a 4, 6 or 8 digit HSN code."));
        String[] many = new String[201];
        for (int i = 0; i < many.length; i++) {
            many[i] = String.valueOf(10000000 + i);
        }
        postJson(owner, preview, change(rate, DAY, null, many)).andExpect(status().isBadRequest());
        postJson(owner, preview, change(rate, DAY, "x".repeat(201), "3004")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("notes"));
        postJson(owner, preview, change(Uuids.v7(), DAY, null, "3004")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_RATE_NOT_FOUND"));
        postJson(owner, preview, change(ended, DAY, null, "3004")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_PERIOD_MISMATCH"));
        postJson(owner, preview, "{\"hsns\":[\"3004\"]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));

        // The saved record is frozen, and its constraints hold in the database too.
        String res = postJson(owner, CHANGES, change(rate, DAY, null, "3004")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(res, "$.id"));
        assertDbRejects(owner, "update hsn_rate_change set notes = 'x' where id = ?", id);
        assertDbRejects(owner, "delete from hsn_rate_change_line where change_id = ?", id);
        assertDbRejects(owner, "delete from hsn_rate_change where id = ?", id);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into hsn_rate_change (id, tenant_id, effective_from, tax_rate_id, rate, cess, hsn_count,
                                             created_at, updated_at)
                values (?, ?, current_date, ?, 5, 0, 0, now(), now())""", Uuids.v7(), owner.tenantId(), rate)))
                .isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "rca", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "rcb", "items-terms");
        UUID rateA = createRate(a, "5", "2026-01-01");
        UUID rateA2 = createRate(a, "18", "2026-01-01");
        createHsn(a, "3004", rateA, "2026-01-01");
        String res = postJson(a, CHANGES, change(rateA2, DAY, null, "3004")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID changeA = UUID.fromString(JsonPath.read(res, "$.id"));
        UUID rateB = createRate(b, "18", "2026-01-01");

        // B sees none of A's changes or mappings, and can't use A's rate.
        call(get(CHANGES), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(CHANGES + "/" + changeA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_CHANGE_NOT_FOUND"));
        postJson(b, CHANGES + "/preview", change(rateA2, DAY, null, "3004")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_RATE_NOT_FOUND"));
        postJson(b, CHANGES + "/preview", change(rateB, DAY, null, "3004")).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].status").value("NEW"));
        call(get(CHANGES), a).andExpect(jsonPath("$.totalItems").value(1));

        // Only taxation.settings.manage (OWNER, ACCOUNTANT) may use the page.
        String body = change(rateA, DAY.plusDays(5), null, "3004");
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            String who = staffBearer(a, role);
            mvc.perform(get(CHANGES).header("Authorization", who)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(CHANGES + "/" + changeA).header("Authorization", who)).andExpect(status().isForbidden());
            mvc.perform(post(CHANGES + "/preview").header("Authorization", who).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andExpect(status().isForbidden());
            mvc.perform(post(CHANGES).header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get(CHANGES)).andExpect(status().isUnauthorized());
        String accountant = staffBearer(a, "ACCOUNTANT");
        mvc.perform(post(CHANGES).header("Authorization", accountant).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- helpers

    private record Shop(UUID company, UUID branch, UUID fy, UUID supplier) {
    }

    private static String change(UUID rate, LocalDate from, String notes, String... hsns) {
        StringBuilder list = new StringBuilder();
        for (String h : hsns) {
            list.append(list.isEmpty() ? "" : ",").append('"').append(h).append('"');
        }
        return "{\"hsns\":[%s],\"taxRateId\":\"%s\",\"effectiveFrom\":\"%s\"%s}".formatted(list, rate, from,
                notes == null ? "" : ",\"notes\":\"" + notes + "\"");
    }

    private UUID createRate(SignedUp who, String rate, String from) throws Exception {
        String res = postJson(who, "/api/v1/tax-rates", "{\"rate\":\"%s\",\"validFrom\":\"%s\"}".formatted(rate, from))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private UUID createHsn(SignedUp who, String hsn, UUID rate, String from) throws Exception {
        String res = postJson(who, "/api/v1/hsn-rates",
                "{\"hsn\":\"%s\",\"taxRateId\":\"%s\",\"validFrom\":\"%s\"}".formatted(hsn, rate, from))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String path, String json) throws Exception {
        return call(post(path).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private void assertDbRejects(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(Exception.class);
    }

    private Shop shop(SignedUp who) {
        Shop shop = new Shop(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", shop.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    shop.branch(), who.tenantId(), shop.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
                    shop.fy(), who.tenantId(), shop.company());
            jdbc.update("""
                    insert into party (id, tenant_id, party_type, name, created_at, updated_at)
                    values (?, ?, 'SUPPLIER', 'Test Supplier', now(), now())""", shop.supplier(), who.tenantId());
            return null;
        });
        return shop;
    }

    private UUID item(SignedUp who, String name, String hsn, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), name, hsn, active));
        return id;
    }

    private UUID batch(SignedUp who, Shop shop, UUID item, String batchNo, String landed) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, purchase_rate,
                                   landed_cost, status, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 10, ?::numeric, ?::numeric, 'ACTIVE', now(), now())""",
                id, who.tenantId(), shop.branch(), item, batchNo, TODAY.plusDays(400), landed, landed));
        return id;
    }

    private void balance(SignedUp who, Shop shop, UUID batch, String qty) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                values (?, ?, ?, ?::numeric, now(), now())""", batch, who.tenantId(), shop.branch(), qty));
    }

    private void order(SignedUp who, Shop shop, UUID item, String status, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into purchase_order (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, status,
                                                cancelled_at, cancel_reason, created_at, updated_at)
                    values (?, ?, ?, ?, ?, date '2026-06-01', ?, ?, ?, ?, now(), now())""", id, who.tenantId(),
                    shop.branch(), shop.fy(), docNo, shop.supplier(), status,
                    "CANCELLED".equals(status) ? java.sql.Timestamp.from(Instant.now()) : null,
                    "CANCELLED".equals(status) ? "Test" : null);
            jdbc.update("""
                    insert into purchase_order_line (id, tenant_id, order_id, line_no, item_id, qty, rate, amount,
                                                     created_at, updated_at)
                    values (?, ?, ?, 1, ?, 5, 2, 10, now(), now())""", Uuids.v7(), who.tenantId(), id, item);
            return null;
        });
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
