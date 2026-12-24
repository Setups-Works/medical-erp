package com.setupsworks.marunthagam.modules.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The home dashboard (/api/v1/dashboard/home: RPT-01, DSH-01, DSH-08, ANX-05) on PostgreSQL 17: the figures from today's
 * bills and stock, the widgets each role gets (by permission, never by role name), where each role lands, the
 * highlights, and another business seeing none of it. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class HomeDashboardIntegrationTest {

    private static final String URL = "/api/v1/dashboard/home";

    @Test
    void ownerSeesTheDaysFiguresAndHighlightsAndAnotherBusinessSeesNone() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "homea", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "homeb", "items-terms");
        Books books = books(a);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        UUID item = Uuids.v7();
        UUID batch = Uuids.v7();
        UUID expired = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("""
                    insert into item (id, tenant_id, name, hsn_code, is_active, created_at, updated_at)
                    values (?, ?, 'Sample tablet', '3004', true, now(), now())""", item, a.tenantId());
            batch(a, books.branch(), item, batch, "B1", today.plusDays(400), "8", "10");
            batch(a, books.branch(), item, expired, "B0", today.minusDays(1), "5", "2");
            return null;
        });
        // Today: one costed bill (2 packs at cost 8, so margin 100 - 16 = 84) and a draft that must not count.
        UUID costed = bill(a, books, books.branch(), "INV-1", today, "POSTED", "112.00", "100.00");
        UUID line = line(a, books.branch(), costed, item, batch, "100.00");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                    source_type, source_id, source_line_id, occurred_at, created_at)
                values (?, ?, ?, ?, -2, 'SALE', 'SALES_INVOICE', ?, ?, now(), now())""",
                Uuids.v7(), a.tenantId(), books.branch(), batch, costed, line));
        bill(a, books, books.branch(), "INV-2", today, "DRAFT", "999.00", "900.00");
        // The first of last month is always inside "the same days last month": a big bill there makes sales fall.
        LocalDate before = today.withDayOfMonth(1).minusMonths(1);
        UUID old = bill(a, books, books.branch(), "INV-0", before, "POSTED", "2240.00", "2000.00");
        line(a, books.branch(), old, item, null, "2000.00");

        mvc.perform(get(URL).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(today.toString()))
                .andExpect(jsonPath("$.landing").value("/dashboard"))
                .andExpect(jsonPath("$.widgets.length()").value(15))
                .andExpect(jsonPath("$.widgets[?(@.code=='TODAY_SALES')].value").value("112.00"))
                .andExpect(jsonPath("$.widgets[?(@.code=='INVOICES')].value").value("1"))
                .andExpect(jsonPath("$.widgets[?(@.code=='GROSS_MARGIN')].value").value("84.00"))
                .andExpect(jsonPath("$.widgets[?(@.code=='NET_SALES')].value").value("112.00"))
                .andExpect(jsonPath("$.widgets[?(@.code=='CREDIT_SALES')].value").value("112.00"))
                .andExpect(jsonPath("$.widgets[?(@.code=='CASH_COLLECTION')].value").value("0.00"))
                .andExpect(jsonPath("$.widgets[?(@.code=='TODAY_PURCHASES')].value").value("0.00"))
                .andExpect(jsonPath("$.widgets[?(@.code=='EXPIRED')].value").value("1"))
                .andExpect(jsonPath("$.widgets[?(@.code=='NEAR_EXPIRY')].value").value("0"))
                .andExpect(jsonPath("$.widgets[?(@.code=='SLOW_MOVING')].value").value("0"))
                .andExpect(jsonPath("$.widgets[?(@.code=='FAST_MOVING')].rows[0].label").value("Sample tablet"))
                .andExpect(jsonPath("$.widgets[?(@.code=='BRANCH_PERFORMANCE')].rows[0].label").value("Main shop"))
                .andExpect(jsonPath("$.insights[0].code").value("SALES_TREND"))
                .andExpect(jsonPath("$.insights[0].tone").value("WARN"))
                .andExpect(jsonPath("$.insights[1].code").value("ITEM_TREND"))
                .andExpect(jsonPath("$.insights[1].params.item").value("Sample tablet"));

        // The overview: today's figures for every branch, for one branch, and never for another business's branch.
        String overview = URL + "/overview";
        mvc.perform(get(overview).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(today.toString()))
                .andExpect(jsonPath("$.kpis[?(@.key=='SALES')].value").value("112.00"))
                .andExpect(jsonPath("$.kpis[?(@.key=='MARGIN_PCT')].value").value("84.0"))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[6].sales").value("112.00"));
        mvc.perform(get(overview).param("branchId", books.branch().toString()).param("period", "DAYS_7")
                        .header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(today.minusDays(6).toString()))
                .andExpect(jsonPath("$.kpis[?(@.key=='SALES')].value").value("112.00"))
                .andExpect(jsonPath("$.paymentTotal").value("112.00"));
        mvc.perform(get(overview).param("branchId", books.branch().toString()).header("Authorization", b.bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(get(overview).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis[?(@.key=='SALES')].value").value("0.00"));
        mvc.perform(get(overview).param("period", "NEVER").header("Authorization", a.bearer()))
                .andExpect(status().isBadRequest());

        // Another business: its own zeros, nothing of A's.
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.widgets[?(@.code=='TODAY_SALES')].value").value("0.00"))
                .andExpect(jsonPath("$.widgets[?(@.code=='EXPIRED')].value").value("0"))
                .andExpect(jsonPath("$.insights.length()").value(0));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void eachRoleGetsOnlyTheWidgetsItsPermissionsAllowAndLandsOnItsOwnHome() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "homer", "items-terms");
        books(a);

        // Billing operator: only bills today, lands on the counter. No margin, money or purchase figure is even sent.
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "BILLING_OPERATOR"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.landing").value("/sales/pos")).andExpect(jsonPath("$.widgets.length()").value(1))
                .andExpect(jsonPath("$.widgets[0].code").value("INVOICES"));
        // Inventory manager: stock and purchase widgets, no margin or money-book figure.
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "INVENTORY_MANAGER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.landing").value("/dashboard/inventory"))
                .andExpect(jsonPath("$.widgets[?(@.code=='LOW_STOCK')]").isNotEmpty())
                .andExpect(jsonPath("$.widgets[?(@.code=='TODAY_PURCHASES')]").isNotEmpty())
                .andExpect(jsonPath("$.widgets[?(@.code=='GROSS_MARGIN')]").isEmpty())
                .andExpect(jsonPath("$.widgets[?(@.code=='RECEIVABLES')]").isEmpty());
        // Accountant: the money book, lands on the financial dashboard.
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "ACCOUNTANT"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.landing").value("/dashboard/finance"))
                .andExpect(jsonPath("$.widgets[?(@.code=='RECEIVABLES')]").isNotEmpty())
                .andExpect(jsonPath("$.widgets[?(@.code=='GROSS_MARGIN')]").isEmpty());
        // Branch manager: home dashboard, but never the owner-only margin.
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "BRANCH_MANAGER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.landing").value("/dashboard"))
                .andExpect(jsonPath("$.widgets[?(@.code=='GROSS_MARGIN')]").isEmpty())
                .andExpect(jsonPath("$.widgets[?(@.code=='INVOICES')]").isNotEmpty());
    }

    private void batch(SignedUp who, UUID branch, UUID item, UUID id, String no, LocalDate expiry, String cost,
            String qty) {
        jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status,
                                   created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 20, ?::numeric, 'ACTIVE', now(), now())""",
                id, who.tenantId(), branch, item, no, Date.valueOf(expiry), cost);
        jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                values (?, ?, ?, ?::numeric, now(), now())""", id, who.tenantId(), branch, qty);
    }

    private UUID bill(SignedUp who, Books books, UUID branch, String docNo, LocalDate date, String status,
            String total, String taxable) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type,
                    customer_name, status, taxable_total, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 'RETAIL', 'Walk in', ?, ?::numeric, ?::numeric, ?, ?, ?)""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, Date.valueOf(date), status, taxable,
                total, "DRAFT".equals(status) ? null : now, now, now));
        return id;
    }

    private UUID line(SignedUp who, UUID branch, UUID invoice, UUID item, UUID batch, String taxable) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, batch_id,
                    qty, rate, gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, 1, ?, 'Sample tablet', ?, 2, 50, 12, ?::numeric, ?::numeric, now(), now())""",
                id, who.tenantId(), branch, invoice, item, batch, taxable, taxable));
        return id;
    }

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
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

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now()),
                           (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company(), books.branch2(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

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
}
