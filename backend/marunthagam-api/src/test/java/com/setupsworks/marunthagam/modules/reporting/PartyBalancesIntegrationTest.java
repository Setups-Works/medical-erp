package com.setupsworks.marunthagam.modules.reporting;

import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.sql.Timestamp;
import java.time.Instant;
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
 * The finance ledgers (/finance/ledgers/customers and /suppliers, PTY-06) on PostgreSQL 17: every row equals that party's
 * own Outstanding page, largest first, owed side only (walk-in bills, advances and nil balances are not listed), the
 * ageing totals add up, filters and paging work, bad input is refused, another business sees nothing and permissions
 * hold. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PartyBalancesIntegrationTest {

    private static final String BASE = "/api/v1/finance/ledgers/";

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

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void receivablesListOwingCustomersLargestFirstMatchingTheirOutstandingPages() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "balmain", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "RETAILER", "Alpha Medicals");
        UUID beta = party(owner, "CUSTOMER", "Beta Customer");
        UUID gamma = party(owner, "CUSTOMER", "Gamma Advance");
        party(owner, "CUSTOMER", "Delta Nothing");
        creditDays(owner, alpha, 30);
        invoice(owner, books, books.branch(), alpha, "INV/1", "2026-07-01", "POSTED", "400");
        invoice(owner, books, books.branch(), alpha, "INV/2", "2026-12-10", "POSTED", "100");
        invoice(owner, books, books.branch(), beta, "INV/3", "2026-06-03", "POSTED", "9000");
        invoice(owner, books, books.branch(), null, "INV/4", "2026-06-02", "POSTED", "777");
        invoice(owner, books, books.branch(), alpha, "INV/5", "2026-06-01", "DRAFT", "888");
        opening(owner, gamma, "300", "CR"); // we owe them: an advance, not a receivable

        call(get(BASE + "customers?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.side").value("DR"))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Beta Customer"))
                .andExpect(jsonPath("$.items[0].balance").value("9000.0000"))
                .andExpect(jsonPath("$.items[1].name").value("Alpha Medicals"))
                .andExpect(jsonPath("$.items[1].balance").value("500.0000"))
                .andExpect(jsonPath("$.items[1].overdue").value("400.0000"))
                .andExpect(jsonPath("$.items[1].notYetDue").value("100.0000"))
                .andExpect(jsonPath("$.total").value("9500.0000"))
                .andExpect(jsonPath("$.overdue").value("9400.0000"))
                .andExpect(jsonPath("$.ageing.length()").value(5))
                .andExpect(jsonPath("$.ageing[0].amount").value("100.0000"))
                .andExpect(jsonPath("$.ageing[4].amount").value("9400.0000"))
                .andExpect(jsonPath("$.items[1].buckets.length()").value(5))
                .andExpect(jsonPath("$.cutShort").value(false));
        // Each row is what that customer's own Outstanding page shows.
        call(get("/api/v1/customers/" + alpha + "/outstanding?asOf=2026-12-15"), owner)
                .andExpect(jsonPath("$.totals.outstanding").value("500.0000"))
                .andExpect(jsonPath("$.totals.overdue").value("400.0000"));
        // Filters and paging.
        call(get(BASE + "customers?asOf=2026-12-15&q=alp"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Medicals"));
        call(get(BASE + "customers?asOf=2026-12-15&overdueOnly=true&size=1&page=1"), owner)
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Medicals"));
        // Before any document: nobody owes.
        call(get(BASE + "customers?asOf=2026-01-01"), owner).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.total").value("0.0000")).andExpect(jsonPath("$.ageing.length()").value(0));
        call(get(BASE + "customers?size=0"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_BALANCES_PAGE_INVALID"));
        call(get(BASE + "customers?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "customers?asOf=2999-01-01"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void payablesListSuppliersWeOweAndAnotherBusinessSeesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "balsup", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "balsup2", "items-terms");
        UUID big = party(owner, "SUPPLIER", "Big Pharma");
        UUID small = party(owner, "SUPPLIER", "Small Distributor");
        UUID refund = party(owner, "SUPPLIER", "Owes Us");
        opening(owner, big, "5000", "CR");
        opening(owner, small, "700", "CR");
        opening(owner, refund, "50", "DR");
        UUID customer = party(owner, "CUSTOMER", "Not A Supplier");
        opening(owner, customer, "10", "DR");

        call(get(BASE + "suppliers"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.side").value("CR"))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Big Pharma"))
                .andExpect(jsonPath("$.items[0].balance").value("5000.0000"))
                .andExpect(jsonPath("$.items[1].name").value("Small Distributor"))
                .andExpect(jsonPath("$.total").value("5700.0000"));
        call(get("/api/v1/suppliers/" + big + "/outstanding"), owner)
                .andExpect(jsonPath("$.totals.outstanding").value("5000.0000"));
        // Another business sees none of it.
        call(get(BASE + "suppliers"), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "customers"), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "customers"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Not A Supplier"));
    }

    @Test
    void theAgeingReportDownloadsAsCsvWithTheScreensFiltersAndATotalsRow() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "balcsv", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "balcsv2", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "RETAILER", "Alpha Medicals");
        UUID beta = party(owner, "CUSTOMER", "Beta Customer");
        UUID gamma = party(owner, "CUSTOMER", "Gamma Fresh");
        UUID supplier = party(owner, "SUPPLIER", "Sigma Pharma");
        creditDays(owner, alpha, 30);
        invoice(owner, books, books.branch(), alpha, "INV/1", "2026-07-01", "POSTED", "400");
        invoice(owner, books, books.branch(), alpha, "INV/2", "2026-12-10", "POSTED", "100");
        invoice(owner, books, books.branch(), beta, "INV/3", "2026-06-03", "POSTED", "9000");
        invoice(owner, books, books.branch(), gamma, "INV/4", "2026-12-14", "POSTED", "50");
        opening(owner, supplier, "250", "CR");
        String url = "/api/v1/finance/ledgers/customers/export";

        MvcResult res = call(get(url + "?asOf=2026-12-15").header("Accept", "text/csv"), owner).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/csv"))).andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("receivables-ageing"))).andReturn();
        String csv = res.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8).replace("\uFEFF", "");
        String[] lines = csv.strip().split("\\R");
        assertThat(lines[0]).startsWith("Customer,Code,Owes us,Overdue,Not yet due,");
        assertThat(csv).contains("Beta Customer").contains("Alpha Medicals").contains("Gamma Fresh").doesNotContain("Sigma Pharma");
        assertThat(csv).contains("Alpha Medicals,,500.00,400.00,100.00").contains("Total,,9550.00,9450.00,100.00");

        // The screen's filters apply: search, overdue only.
        String searched = call(get(url + "?asOf=2026-12-15&q=alp"), owner).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(searched).contains("Alpha Medicals").doesNotContain("Beta Customer").contains("Total,,500.00,400.00,100.00");
        String overdue = call(get(url + "?asOf=2026-12-15&overdueOnly=true"), owner).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(overdue).contains("Gamma Fresh").contains("Total,,9550.00,9450.00,100.00");
        // A party with nothing overdue drops out: the retailer paid up by the as-of date.
        String none = call(get(url + "?asOf=2026-12-10&overdueOnly=true&q=gamma"), owner).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(none).doesNotContain("Gamma Fresh").contains("Total,,0.00,0.00,0.00");
        // Payables, audited, permission, another business.
        String payables = call(get("/api/v1/finance/ledgers/suppliers/export?asOf=2026-12-15"), owner).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(payables).contains("Supplier,Code,We owe,Overdue,Not yet due").contains("Sigma Pharma").contains("250.00");
        assertThat(count(owner, "select count(*) from audit_log where action = 'EXPORT' and summary like '%ageing%'")).isGreaterThanOrEqualTo(3);
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "ACCOUNTANT"))).andExpect(status().isOk());
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        String empty = call(get(url + "?asOf=2026-12-15"), other).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(empty).doesNotContain("Alpha Medicals").contains("Total,,0.00,0.00,0.00");
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    @Test
    void permissionsAndSignIn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "balperm", "items-terms");
        mvc.perform(get(BASE + "customers")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "suppliers")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "customers").header("Authorization", staffBearer(owner, "ACCOUNTANT")))
                .andExpect(status().isOk());
        mvc.perform(get(BASE + "suppliers").header("Authorization", staffBearer(owner, "BILLING_OPERATOR")))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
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

    private UUID branch(SignedUp who, Books books, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                    city, state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), books.company(), name, code));
        return id;
    }

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private void creditDays(SignedUp who, UUID party, int days) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set credit_days = ? where id = ?", days, party));
    }

    private void opening(SignedUp who, UUID party, String amount, String side) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set opening_balance = ?::numeric, opening_side = ? where id = ?", amount, side, party));
    }

    /** A header-only invoice: the ledger reads the grand total. A null customer is a walk-in bill. */
    private void invoice(SignedUp who, Books books, UUID branch, UUID customer, String docNo, String date, String status,
            String grand) {
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    status, taxable_total, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.company(), books.fy(), docNo, date, customer, status, grand,
                grand, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()),
                cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? "Synthetic test cancel" : null));
    }

    private void creditNote(SignedUp who, Books books, UUID branch, UUID customer, String docNo, String date,
            String status, String settleMode, String grand) {
        boolean posted = "POSTED".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, party_id,
                    settle_mode, status, taxable_total, grand_total, posted_at, cancelled_at, cancel_reason,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.fy(), docNo, date, customer, settleMode, status, grand, grand,
                posted ? Timestamp.from(Instant.now()) : null, cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Synthetic test cancel" : null));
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
