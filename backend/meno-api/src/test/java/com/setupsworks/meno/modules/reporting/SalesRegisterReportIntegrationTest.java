package com.setupsworks.meno.modules.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.identity.domain.AppUser;
import com.setupsworks.meno.modules.identity.repository.AppUserRepository;
import com.setupsworks.meno.modules.notification.api.EmailSender;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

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
 * Sales, POS and sales-return registers and trends (RPT-02, ANX-06, ANX-07) on PostgreSQL 17: posted documents only,
 * grouping, filters, paging, CSV, permission and no leakage between businesses. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesRegisterReportIntegrationTest {

    private static final String URL = "/api/v1/reports/sales";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void registersGroupAndFilterPostedSalesOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "salesreg", "items-terms");
        Books b = books(owner);
        UUID ravi = party(owner, "Ravi Medicals");
        money(owner, invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED", ravi, null), "100", "5");
        money(owner, invoice(owner, b, b.branch2(), "INV-2", "2026-06-15", "POSTED", null, "Meena"), "300", "15");
        money(owner, invoice(owner, b, b.branch(), "INV-3", "2026-06-20", "CANCELLED", ravi, null), "999", "1");
        money(owner, invoice(owner, b, b.branch(), "INV-4", "2026-06-21", "DRAFT", ravi, null), "999", "1");

        call(get(URL + "/register?by=MONTH"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].key").value("2026-06"))
                .andExpect(jsonPath("$.items[0].total").value("315.0000"))
                .andExpect(jsonPath("$.items[1].tax").value("5.0000"));
        call(get(URL + "/register?by=DAY&to=2026-05-31"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].key").value("2026-05-10"));
        call(get(URL + "/register?by=CUSTOMER"), owner).andExpect(jsonPath("$.items[0].label").value("Meena"))
                .andExpect(jsonPath("$.items[1].label").value("Ravi Medicals"));
        call(get(URL + "/register?by=BRANCH"), owner).andExpect(jsonPath("$.items[0].label").value("Second shop"));
        call(get(URL + "/register?by=DOCTOR"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].bills").value(2));
        call(get(URL + "/register?by=USER&size=1&page=5"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(URL + "/bills").param("q", "ravi"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].docNo").value("INV-1"))
                .andExpect(jsonPath("$.items[0].total").value("105.0000"));
        call(get(URL + "/bills?branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "/shifts"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/returns"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        call(get(URL + "/register?by=WEEK"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/bills?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(URL + "/returns?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));
        call(get(URL + "/trends?months=14"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_TREND_MONTHS_INVALID"));

        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        money(owner, invoice(owner, b, b.branch(), "INV-5", today, "POSTED", null, null), "200", "10");
        call(get(URL + "/trends?months=2"), owner).andExpect(jsonPath("$.months.length()").value(2))
                .andExpect(jsonPath("$.months[1].month").value(today.substring(0, 7)))
                .andExpect(jsonPath("$.months[1].sales").value("210.0000"));

        for (String path : new String[] { "/export/register?by=MONTH", "/export/bills", "/export/shifts",
                "/export/returns" }) {
            call(get(URL + path).header("Accept", "text/csv"), owner).andExpect(status().isOk());
        }
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "salesrega", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "salesregb", "items-terms");
        Books b = books(a);
        money(a, invoice(a, b, b.branch(), "INV-1", "2026-05-10", "POSTED", null, "Someone"), "100", "5");

        for (String path : new String[] { "/register?by=MONTH", "/bills", "/shifts", "/returns",
                "/bills?branchId=" + b.branch() }) {
            call(get(URL + path), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        }
        for (String role : new String[] { "BRANCH_MANAGER", "ACCOUNTANT", "AUDITOR" }) {
            mvc.perform(get(URL + "/bills").header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
        String billing = staffBearer(a, "BILLING_OPERATOR");
        for (String path : new String[] { "/register?by=DAY", "/bills", "/shifts", "/returns", "/trends",
                "/export/bills" }) {
            mvc.perform(get(URL + path).header("Authorization", billing)).andExpect(status().isForbidden());
        }
        mvc.perform(get(URL + "/bills")).andExpect(status().isUnauthorized());
    }

    @Test
    void customerWiseSalesCompareThePeriodWithTheOneBeforeAndGiveEachCustomerAStatus() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "custsales", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "custsales2", "items-terms");
        Books b = books(owner);
        UUID ravi = party(owner, "Ravi Medicals");
        UUID meena = party(owner, "Meena Stores");
        UUID sita = party(owner, "Sita Pharma");
        UUID nila = party(owner, "Nila Clinic");
        // The period is 1 to 30 June; the one before is 2 to 31 May.
        money(owner, invoice(owner, b, b.branch(), "P-1", "2026-05-10", "POSTED", ravi, null), "100", "0");
        money(owner, invoice(owner, b, b.branch(), "P-2", "2026-05-12", "POSTED", meena, null), "500", "0");
        money(owner, invoice(owner, b, b.branch(), "P-3", "2026-05-15", "POSTED", sita, null), "200", "0");
        money(owner, invoice(owner, b, b.branch(), "C-1", "2026-06-10", "POSTED", ravi, null), "300", "0");
        money(owner, invoice(owner, b, b.branch(), "C-2", "2026-06-11", "POSTED", meena, null), "100", "0");
        money(owner, invoice(owner, b, b.branch(), "C-3", "2026-06-12", "POSTED", nila, null), "250", "0");
        money(owner, invoice(owner, b, b.branch(), "C-4", "2026-06-13", "POSTED", null, null), "50", "0");
        money(owner, invoice(owner, b, b.branch(), "C-5", "2026-06-14", "CANCELLED", ravi, null), "999", "0");
        String url = URL + "/customers?from=2026-06-01&to=2026-06-30";

        call(get(url), owner).andExpect(status().isOk()).andExpect(jsonPath("$.previousFrom").value("2026-05-02")).andExpect(jsonPath("$.previousTo").value("2026-05-31"))
                .andExpect(jsonPath("$.totalItems").value(4)).andExpect(jsonPath("$.summary.customers").value(3)).andExpect(jsonPath("$.summary.sales").value("700.00")).andExpect(jsonPath("$.summary.walkInSales").value("50.00"))
                .andExpect(jsonPath("$.summary.byStatus.GROWING").value(1)).andExpect(jsonPath("$.summary.byStatus.DECLINING").value(1)).andExpect(jsonPath("$.summary.byStatus.DORMANT").value(1)).andExpect(jsonPath("$.summary.byStatus.NEW").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Ravi Medicals")).andExpect(jsonPath("$.items[0].status").value("GROWING")).andExpect(jsonPath("$.items[0].changePct").value("200.00")).andExpect(jsonPath("$.items[0].sales").value("300.00"))
                .andExpect(jsonPath("$.items[0].previousSales").value("100.00")).andExpect(jsonPath("$.items[0].averageBill").value("300.00"))
                .andExpect(jsonPath("$.items[1].name").value("Nila Clinic")).andExpect(jsonPath("$.items[1].status").value("NEW")).andExpect(jsonPath("$.items[1].changePct").doesNotExist())
                .andExpect(jsonPath("$.items[2].name").value("Meena Stores")).andExpect(jsonPath("$.items[2].status").value("DECLINING")).andExpect(jsonPath("$.items[2].changePct").value("-80.00"))
                .andExpect(jsonPath("$.items[3].name").value("Sita Pharma")).andExpect(jsonPath("$.items[3].status").value("DORMANT")).andExpect(jsonPath("$.items[3].sales").value("0.00"));
        // The share is of what named customers bought (650): Ravi 300 is 46.15.
        call(get(url), owner).andExpect(jsonPath("$.items[0].sharePct").value("46.15"));
        call(get(url + "&status=dormant"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Sita Pharma"));
        call(get(url + "&q=rav"), owner).andExpect(jsonPath("$.items[0].name").value("Ravi Medicals"));
        call(get(url + "&size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.items[0].name").value("Meena Stores"));
        // Defaults and rules.
        call(get(URL + "/customers"), owner).andExpect(status().isOk());
        call(get(url + "&status=BOGUS"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_CUSTOMER_STATUS_INVALID"));
        call(get(URL + "/customers?from=2026-07-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(URL + "/customers?from=2020-01-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_TOO_LARGE"));
        // The file: the same rows, audited.
        String csv = call(get(URL + "/customers/export?from=2026-06-01&to=2026-06-30").header("Accept", "text/csv"), owner).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(csv).contains("Customer,Bills,Sales,Previous period,Change %,Share %,Average bill,Status").contains("Ravi Medicals,1,300.00,100.00,200.00,46.15,300.00,GROWING").contains("Sita Pharma,0,0.00,200.00");
        // Permissions and another business.
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        call(get(url), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.summary.sales").value("0.00"));
    }

    private void money(SignedUp who, UUID invoice, String taxable, String tax) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                update sales_invoice set gross_total = ?::numeric, taxable_total = ?::numeric,
                    cgst_total = ?::numeric, grand_total = ?::numeric + ?::numeric where id = ?""",
                taxable, taxable, tax, taxable, tax, invoice));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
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

    private UUID item(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, ?, ?, '3004', true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    private UUID party(SignedUp who, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
        return id;
    }

    /** One invoice header with zero money; the lines carry the figures this report reads. */
    private UUID invoice(SignedUp who, Books books, UUID branch, String docNo, String date, String status, UUID party,
            String customerName) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, status, gross_total, discount_total, taxable_total, cgst_total, sgst_total,
                    round_off, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?, 0, 0, 0, 0, 0, 0, 0, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, party, customerName, status,
                draft ? null : Timestamp.from(Instant.now()), cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Returned by the customer" : null));
        return id;
    }

    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo, UUID item, String batchNo, String expiry,
            String qty, String free) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, batch_no,
                    expiry_date, qty, free_qty, rate, gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 'snapshot', ?, ?::date, ?::numeric, ?::numeric, 10, 5, 10, 10.5, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, invoice, lineNo, item, batchNo, expiry, qty, free));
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
