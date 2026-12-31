package com.setupsworks.marunthagam.modules.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.sales.api.DashboardCount;
import com.setupsworks.marunthagam.modules.sales.api.DispatchCounts;
import com.setupsworks.marunthagam.modules.sales.api.WholesaleOrderCounts;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The Wholesale dashboard (DSH-03) receivables, credit breaches, salesman performance and the orders / dispatch
 * facades on PostgreSQL 17. Receivables are compared with the Customer outstanding page of every customer. Synthetic data.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import({ TestcontainersConfiguration.class, WholesaleDashboardReportingIntegrationTest.FakeCounts.class })
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class WholesaleDashboardReportingIntegrationTest {

    private static final String URL = "/api/v1/dashboard/wholesale";

    /** What the order and dispatch modules provide: a fake proves the tiles turn READY with the counts. */
    @TestConfiguration
    static class FakeCounts {

        // Primary: the real sales module now provides these counts too, and this test wants fixed numbers.
        @Bean
        @org.springframework.context.annotation.Primary
        WholesaleOrderCounts orderCounts() {
            return tenant -> List.of(new DashboardCount("OPEN", "Open", 4), new DashboardCount("PACKED", "Packed", 2),
                    new DashboardCount("INVOICED", "Invoiced", 0));
        }

        @Bean
        @org.springframework.context.annotation.Primary
        DispatchCounts dispatchCounts() {
            return (tenant, today) -> List.of(new DashboardCount("TO_DISPATCH", "To dispatch", 3),
                    new DashboardCount("DISPATCHED", "Dispatched", 1));
        }
    }

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void receivablesCreditBreachesAndSalesmenAgreeWithTheCustomerPages() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "whra", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "whrb", "items-terms");
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        Books books = books(a);
        UUID s1 = salesman(a, "S1", "Arun");
        UUID s2 = salesman(a, "S2", "Bala");
        UUID ravi = party(a, "Ravi Medicals", "1000", 30);
        UUID group = group(a, "Hospitals", "500", 30);
        UUID grp = party(a, "Hospital One", null, null);
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("update party set party_group_id = ? where id = ?", group, grp));
        UUID anand = party(a, "Anand Stores", null, null);
        UUID rx = party(a, "Rx Corner", "100", null);
        UUID old = party(a, "Old Traders", null, 30);
        setup(a, ravi, s1);
        setup(a, grp, s2);
        setup(a, rx, s1);

        invoice(a, books, "W-1", today, "WHOLESALE", "POSTED", ravi, "1500");
        invoice(a, books, "W-2", today, "WHOLESALE", "POSTED", anand, "400");
        invoice(a, books, "W-3", today, "WHOLESALE", "POSTED", grp, "450");
        invoice(a, books, "W-4", today, "WHOLESALE", "POSTED", rx, "50");
        invoice(a, books, "W-5", today.minusDays(40), "WHOLESALE", "POSTED", old, "200");
        invoice(a, books, "W-6", today, "WHOLESALE", "CANCELLED", ravi, "999");
        invoice(a, books, "W-7", today, "WHOLESALE", "DRAFT", ravi, "999");
        invoice(a, books, "R-1", today, "RETAIL", "POSTED", null, "999");
        receipt(a, books, rx, "REC-1", today, "20");

        String body = mvc.perform(get(URL).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.showReceivables").value(true))
                .andExpect(jsonPath("$.showCreditBreaches").value(true))
                .andExpect(jsonPath("$.tiles[?(@.key=='RECEIVABLES')].status").value("READY"))
                .andExpect(jsonPath("$.tiles[?(@.key=='RECEIVABLES')].value").value("2580.00"))
                .andExpect(jsonPath("$.tiles[?(@.key=='CREDIT_LIMIT_BREACHES')].value").value("1"))
                .andExpect(jsonPath("$.tiles[?(@.key=='SALESMAN_PERFORMANCE')].value").value("2"))
                .andExpect(jsonPath("$.tiles[?(@.key=='SALES_THIS_MONTH')].value").value("2400.00"))
                .andExpect(jsonPath("$.tiles[?(@.key=='BILLS_TODAY')].value").value("4"))
                .andExpect(jsonPath("$.tiles[?(@.key=='ORDERS_BY_STATUS')].value").value("6"))
                .andExpect(jsonPath("$.tiles[?(@.key=='DISPATCH')].value").value("4"))
                .andExpect(jsonPath("$.receivables.total").value("2580.0000"))
                .andExpect(jsonPath("$.receivables.overdue").value("200.0000"))
                .andExpect(jsonPath("$.receivables.customers").value(5))
                .andExpect(jsonPath("$.receivables.topDebtors.length()").value(5))
                .andExpect(jsonPath("$.receivables.topDebtors[0].name").value("Ravi Medicals"))
                .andExpect(jsonPath("$.receivables.topDebtors[0].outstanding").value("1500.0000"))
                .andExpect(jsonPath("$.receivables.topDebtors[4].name").value("Rx Corner"))
                .andExpect(jsonPath("$.receivables.topDebtors[4].outstanding").value("30.0000"))
                .andExpect(jsonPath("$.creditBreaches.overLimit").value(1))
                .andExpect(jsonPath("$.creditBreaches.nearLimit").value(1))
                .andExpect(jsonPath("$.creditBreaches.top.length()").value(1))
                .andExpect(jsonPath("$.creditBreaches.top[0].name").value("Ravi Medicals"))
                .andExpect(jsonPath("$.creditBreaches.top[0].creditLimit").value("1000.0000"))
                .andExpect(jsonPath("$.creditBreaches.top[0].outstanding").value("1500.0000"))
                .andExpect(jsonPath("$.creditBreaches.top[0].overBy").value("500.0000"))
                .andExpect(jsonPath("$.salesmen.length()").value(3))
                .andExpect(jsonPath("$.salesmen[0].kind").value("SALESMAN"))
                .andExpect(jsonPath("$.salesmen[0].name").value("Arun"))
                .andExpect(jsonPath("$.salesmen[0].invoices").value(2))
                .andExpect(jsonPath("$.salesmen[0].total").value("1550.00"))
                .andExpect(jsonPath("$.salesmen[0].sharePct").value("64.58"))
                .andExpect(jsonPath("$.salesmen[1].name").value("Bala"))
                .andExpect(jsonPath("$.salesmen[1].total").value("450.00"))
                .andExpect(jsonPath("$.salesmen[2].kind").value("UNASSIGNED"))
                .andExpect(jsonPath("$.salesmen[2].invoices").value(1))
                .andExpect(jsonPath("$.salesmen[2].total").value("400.00"))
                .andExpect(jsonPath("$.orderStatuses.length()").value(3))
                .andExpect(jsonPath("$.orderStatuses[0].label").value("Open"))
                .andExpect(jsonPath("$.orderStatuses[0].count").value(4))
                .andExpect(jsonPath("$.dispatchStages[0].code").value("TO_DISPATCH"))
                .andReturn().getResponse().getContentAsString();

        // The ageing buckets add up to what is owed, and the total is the sum of every customer's outstanding page.
        List<String> amounts = JsonPath.read(body, "$.receivables.ageing[*].amount");
        BigDecimal aged = amounts.stream().map(BigDecimal::new).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(aged).isEqualByComparingTo("2580");
        assertThat(new BigDecimal((String) JsonPath.read(body, "$.receivables.ageing[0].amount"))).isEqualByComparingTo("2380");
        BigDecimal pages = BigDecimal.ZERO;
        for (UUID customer : List.of(ravi, grp, anand, rx, old)) {
            String page = mvc.perform(get("/api/v1/customers/" + customer + "/outstanding").header("Authorization", a.bearer()))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat((String) JsonPath.read(page, "$.totals.outstandingSide")).isEqualTo("DR");
            pages = pages.add(new BigDecimal((String) JsonPath.read(page, "$.totals.outstanding")));
        }
        assertThat(new BigDecimal((String) JsonPath.read(body, "$.receivables.total"))).isEqualByComparingTo(pages);

        // Another business sees none of it.
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.receivables.total").value("0.0000"))
                .andExpect(jsonPath("$.receivables.topDebtors").isEmpty())
                .andExpect(jsonPath("$.creditBreaches.overLimit").value(0))
                .andExpect(jsonPath("$.salesmen").isEmpty())
                .andExpect(jsonPath("$.tiles[?(@.key=='SALES_THIS_MONTH')].value").value("0.00"));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void salesmenBeyondTheTopFiveAreOneOthersRow() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "whrc", "items-terms");
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        Books books = books(a);
        for (int i = 1; i <= 7; i++) {
            UUID man = salesman(a, "M" + i, "Man " + i);
            UUID customer = party(a, "Customer " + i, null, null);
            setup(a, customer, man);
            invoice(a, books, "X-" + i, today, "WHOLESALE", "POSTED", customer, String.valueOf(i * 100));
        }
        mvc.perform(get(URL).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.salesmen.length()").value(6))
                .andExpect(jsonPath("$.salesmen[0].name").value("Man 7"))
                .andExpect(jsonPath("$.salesmen[4].name").value("Man 3"))
                .andExpect(jsonPath("$.salesmen[5].kind").value("OTHERS"))
                .andExpect(jsonPath("$.salesmen[5].invoices").value(2))
                .andExpect(jsonPath("$.salesmen[5].total").value("300.00"))
                .andExpect(jsonPath("$.salesmen[5].sharePct").value("10.71"))
                .andExpect(jsonPath("$.tiles[?(@.key=='SALESMAN_PERFORMANCE')].value").value("7"));
    }

    @Test
    void receivablesAndBreachesAreLeftOutWithoutTheOutstandingPermission() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "whrd", "items-terms");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            Timestamp now = Timestamp.from(Instant.now());
            jdbc.update("insert into role_override (tenant_id, role, created_at, updated_at) values (?, 'BRANCH_MANAGER', ?, ?)",
                    a.tenantId(), now, now);
            jdbc.update("insert into role_permission (role, permission_code, tenant_id) values ('BRANCH_MANAGER', 'sales.wholesale.view', ?)",
                    a.tenantId());
            return null;
        });
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "BRANCH_MANAGER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.showReceivables").value(false))
                .andExpect(jsonPath("$.showCreditBreaches").value(false))
                .andExpect(jsonPath("$.receivables").doesNotExist())
                .andExpect(jsonPath("$.creditBreaches").doesNotExist())
                .andExpect(jsonPath("$.tiles[?(@.key=='RECEIVABLES')]").isEmpty())
                .andExpect(jsonPath("$.tiles[?(@.key=='CREDIT_LIMIT_BREACHES')]").isEmpty())
                .andExpect(jsonPath("$.tiles[?(@.key=='SALES_TODAY')].status").value("READY"));
    }

    // ---------------------------------------------------------------- helpers

    private void invoice(SignedUp who, Books books, String docNo, LocalDate date, String type, String status, UUID party,
            String total) {
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type,
                    party_id, customer_name, status, grand_total, posted_at, cancelled_at, cancel_reason, created_at,
                    updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Synthetic customer', ?, ?::numeric, ?, ?, ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), books.branch(), books.company(), books.fy(), docNo, Date.valueOf(date),
                type, party, status, total, draft ? null : now, cancelled ? now : null, cancelled ? "Wrong" : null, now,
                now));
    }

    private void receipt(SignedUp who, Books books, UUID customer, String docNo, LocalDate date, String amount) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into customer_receipt (id, tenant_id, branch_id, fy_id, doc_no, customer_id, receipt_date, amount,
                    mode_code, mode_label, status, created_at, created_by, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?::numeric, 'CASH', 'Cash', 'RECORDED', ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), books.branch(), books.fy(), docNo, customer, Date.valueOf(date), amount, now,
                who.userId(), now));
    }

    private UUID salesman(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into salesman (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), code, name, now, now));
        return id;
    }

    private void setup(SignedUp who, UUID party, UUID salesman) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into customer_sales_setup (tenant_id, party_id, salesman_id, created_at, updated_at)
                values (?, ?, ?, ?, ?)""", who.tenantId(), party, salesman, now, now));
    }

    private UUID party(SignedUp who, String name, String limit, Integer days) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, credit_limit, credit_days, created_at, updated_at)
                values (?, ?, 'CUSTOMER', ?, true, ?::numeric, ?, ?, ?)""", id, who.tenantId(), name, limit, days, now,
                now));
        return id;
    }

    private UUID group(SignedUp who, String name, String limit, Integer days) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party_group (id, tenant_id, name, credit_limit, credit_days, is_active, created_at, updated_at)
                values (?, ?, ?, ?::numeric, ?, true, ?, ?)""", id, who.tenantId(), name, limit, days, now, now));
        return id;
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
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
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
