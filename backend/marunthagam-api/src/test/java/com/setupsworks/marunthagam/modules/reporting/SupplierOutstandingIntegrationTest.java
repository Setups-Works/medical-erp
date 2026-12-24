package com.setupsworks.marunthagam.modules.reporting;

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
 * Supplier outstanding (/masters/suppliers/[id]/outstanding, PTY-06 + ACC-09) on PostgreSQL 17: open bills after debit
 * notes clear the oldest first, settled bills left out, drafts / reversed / cancelled never counted, bucket
 * boundaries, as-of date, opening balance, branch filter, paging, validation, 404 for unknown / customer / another
 * tenant's supplier, permissions (OWNER and ACCOUNTANT only). Documents are inserted directly because nothing
 * creates them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SupplierOutstandingIntegrationTest {

    private static final String BASE = "/api/v1/suppliers/";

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
    void openBillsAfterDebitNotesFifoAndBuckets() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "outmain", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID other = party(owner, "SUPPLIER", "Beta Pharma");
        creditDays(owner, supplier, 30);
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-07-01", "POSTED", "400"); // due 07-31: 137 days late
        invoice(owner, books, books.branch(), supplier, "PI/2", "2026-11-01", "POSTED", "200"); // due 12-01: 14 days late
        invoice(owner, books, books.branch(), supplier, "PI/3", "2026-12-10", "POSTED", "100"); // due 01-09: not yet due
        invoice(owner, books, books.branch(), supplier, "PI/4", "2026-06-01", "POSTED", "50");  // due 07-01: settled by DN/1
        invoice(owner, books, books.branch(), supplier, "PI/5", "2026-06-01", "REVERSED", "999");
        invoice(owner, books, books.branch(), supplier, "PI/6", "2026-06-02", "DRAFT", "888");
        invoice(owner, books, books.branch(), other, "PI/7", "2026-06-03", "POSTED", "9000");
        debitNote(owner, books, books.branch(), supplier, "DN/1", "2026-12-01", "POSTED", "200"); // 50 + 150 of PI/1
        debitNote(owner, books, books.branch(), supplier, "DN/2", "2026-12-02", "DRAFT", "70");
        debitNote(owner, books, books.branch(), supplier, "DN/3", "2026-12-03", "CANCELLED", "60");

        call(get(BASE + supplier + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.supplier.creditDays").value(30))
                .andExpect(jsonPath("$.asOf").value("2026-12-15"))
                .andExpect(jsonPath("$.basis").value("INVOICE_DATE_PLUS_CREDIT_DAYS"))
                .andExpect(jsonPath("$.openingRecorded").value(false))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.bills.length()").value(3))
                .andExpect(jsonPath("$.bills[0].docNo").value("PI/1"))
                .andExpect(jsonPath("$.bills[0].dueDate").value("2026-07-31"))
                .andExpect(jsonPath("$.bills[0].billAmount").value("400.0000"))
                .andExpect(jsonPath("$.bills[0].settledByDebitNotes").value("150.0000"))
                .andExpect(jsonPath("$.bills[0].openAmount").value("250.0000"))
                .andExpect(jsonPath("$.bills[0].daysOverdue").value(137))
                .andExpect(jsonPath("$.bills[0].bucketLabel").value("Over 90 days"))
                .andExpect(jsonPath("$.bills[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.bills[1].docNo").value("PI/2"))
                .andExpect(jsonPath("$.bills[1].settledByDebitNotes").value("0.0000"))
                .andExpect(jsonPath("$.bills[1].daysOverdue").value(14))
                .andExpect(jsonPath("$.bills[1].bucketLabel").value("1 to 30 days"))
                .andExpect(jsonPath("$.bills[2].docNo").value("PI/3"))
                .andExpect(jsonPath("$.bills[2].daysOverdue").value(0))
                .andExpect(jsonPath("$.bills[2].bucketLabel").value("Not yet due"))
                .andExpect(jsonPath("$.totals.billed").value("750.0000"))
                .andExpect(jsonPath("$.totals.debitNotes").value("200.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("550.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("CR"))
                .andExpect(jsonPath("$.totals.overdue").value("450.0000"))
                .andExpect(jsonPath("$.totals.notYetDue").value("100.0000"))
                .andExpect(jsonPath("$.totals.unappliedCredit").value("0.0000"))
                .andExpect(jsonPath("$.ageing.buckets.length()").value(5))
                .andExpect(jsonPath("$.ageing.buckets[0].amount").value("100.0000"))
                .andExpect(jsonPath("$.ageing.buckets[1].amount").value("200.0000"))
                .andExpect(jsonPath("$.ageing.buckets[4].amount").value("250.0000"))
                .andExpect(jsonPath("$.ageing.total").value("550.0000"))
                .andExpect(jsonPath("$.branches.length()").value(1))
                .andExpect(jsonPath("$.notes[0]").value(org.hamcrest.Matchers.containsString("Payments recorded on the Payments page are included")));
        // An earlier as-of date leaves later bills and debit notes out: PI/1 and PI/4 only, DN/1 not yet raised.
        call(get(BASE + supplier + "/outstanding?asOf=2026-08-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.bills[0].docNo").value("PI/4"))
                .andExpect(jsonPath("$.bills[0].openAmount").value("50.0000"))
                .andExpect(jsonPath("$.bills[1].docNo").value("PI/1"))
                .andExpect(jsonPath("$.bills[1].openAmount").value("400.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("450.0000"));
    }

    @Test
    void bucketBoundariesAndNoCreditDaysUseTheBillDate() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "outedge", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Edge Supplier");
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-12-15", "POSTED", "1"); // due today: not yet due
        invoice(owner, books, books.branch(), supplier, "PI/2", "2026-11-15", "POSTED", "2"); // 30 late
        invoice(owner, books, books.branch(), supplier, "PI/3", "2026-11-14", "POSTED", "3"); // 31 late
        invoice(owner, books, books.branch(), supplier, "PI/4", "2026-09-16", "POSTED", "4"); // 90 late
        invoice(owner, books, books.branch(), supplier, "PI/5", "2026-09-15", "POSTED", "5"); // 91 late

        call(get(BASE + supplier + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.basis").value("INVOICE_DATE"))
                .andExpect(jsonPath("$.supplier.creditDays").doesNotExist())
                // oldest due date first
                .andExpect(jsonPath("$.bills[0].docNo").value("PI/5"))
                .andExpect(jsonPath("$.bills[0].bucketLabel").value("Over 90 days"))
                .andExpect(jsonPath("$.bills[1].docNo").value("PI/4"))
                .andExpect(jsonPath("$.bills[1].bucketLabel").value("61 to 90 days"))
                .andExpect(jsonPath("$.bills[2].bucketLabel").value("31 to 60 days"))
                .andExpect(jsonPath("$.bills[3].bucketLabel").value("1 to 30 days"))
                .andExpect(jsonPath("$.bills[3].daysOverdue").value(30))
                .andExpect(jsonPath("$.bills[4].bucketLabel").value("Not yet due"))
                .andExpect(jsonPath("$.totals.overdue").value("14.0000"))
                .andExpect(jsonPath("$.totals.notYetDue").value("1.0000"));
    }

    @Test
    void openingBalanceIsNotABillButCountsAsTheOldestAmount() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "outopen", "items-terms");
        Books books = books(owner);
        UUID cr = party(owner, "SUPPLIER", "Cr Opening Supplier");
        opening(owner, cr, "250", "CR");
        invoice(owner, books, books.branch(), cr, "PI/1", "2026-12-10", "POSTED", "100");
        debitNote(owner, books, books.branch(), cr, "DN/1", "2026-12-11", "POSTED", "50");
        call(get(BASE + cr + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingRecorded").value(true))
                .andExpect(jsonPath("$.openingBalance.amount").value("250.0000"))
                .andExpect(jsonPath("$.openingBalance.side").value("CR"))
                // the debit note clears the oldest amount first: the opening balance
                .andExpect(jsonPath("$.openingStillOpen").value("200.0000"))
                .andExpect(jsonPath("$.bills.length()").value(1))
                .andExpect(jsonPath("$.bills[0].openAmount").value("100.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("300.0000"))
                .andExpect(jsonPath("$.ageing.buckets[4].amount").value("200.0000"));

        UUID dr = party(owner, "SUPPLIER", "Dr Opening Supplier");
        opening(owner, dr, "150", "DR");
        invoice(owner, books, books.branch(), dr, "PI/2", "2026-12-01", "POSTED", "100");
        invoice(owner, books, books.branch(), dr, "PI/3", "2026-12-05", "POSTED", "100");
        // a Dr opening balance of 150 clears PI/2 and half of PI/3
        call(get(BASE + dr + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.side").value("DR"))
                .andExpect(jsonPath("$.bills.length()").value(1))
                .andExpect(jsonPath("$.bills[0].docNo").value("PI/3"))
                .andExpect(jsonPath("$.bills[0].openAmount").value("50.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("50.0000"));
    }

    @Test
    void settledSupplierAndDebitBalanceAndEmptySupplierShowNoBills() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "outzero", "items-terms");
        Books books = books(owner);
        UUID settled = party(owner, "SUPPLIER", "Settled Supplier");
        invoice(owner, books, books.branch(), settled, "PI/1", "2026-12-01", "POSTED", "100");
        debitNote(owner, books, books.branch(), settled, "DN/1", "2026-12-02", "POSTED", "160");
        call(get(BASE + settled + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(0)).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value("60.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("DR"))
                .andExpect(jsonPath("$.totals.unappliedCredit").value("60.0000"))
                .andExpect(jsonPath("$.totals.overdue").value("0.0000"));

        UUID quiet = party(owner, "SUPPLIER", "Quiet Supplier");
        call(get(BASE + quiet + "/outstanding"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.totals.billed").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("NIL"))
                .andExpect(jsonPath("$.ageing.total").value("0.0000"))
                .andExpect(jsonPath("$.branches.length()").value(0));
    }

    @Test
    void branchFilterNarrowsBillsAndLeavesTheOpeningBalanceOut() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "outbranch", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books, "Second shop", "SECOND");
        UUID supplier = party(owner, "SUPPLIER", "Two Branch Supplier");
        opening(owner, supplier, "100", "CR");
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-12-01", "POSTED", "1000");
        invoice(owner, books, second, supplier, "PI/2", "2026-12-02", "POSTED", "2000");
        debitNote(owner, books, second, supplier, "DN/1", "2026-12-03", "POSTED", "300");

        call(get(BASE + supplier + "/outstanding?asOf=2026-12-15&branchId=" + second), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.side").value("NIL"))
                .andExpect(jsonPath("$.bills.length()").value(1))
                .andExpect(jsonPath("$.bills[0].docNo").value("PI/2"))
                .andExpect(jsonPath("$.bills[0].openAmount").value("1700.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("1700.0000"))
                .andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.notes[?(@ =~ /.*not to a branch.*/)]").isNotEmpty());
        call(get(BASE + supplier + "/outstanding?branchId=" + UUID.randomUUID()), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(0)).andExpect(jsonPath("$.totals.outstanding").value("0.0000"));
    }

    @Test
    void billListIsPagedButTotalsCoverEveryBill() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "outpage", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Paged Supplier");
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-12-01", "POSTED", "10");
        invoice(owner, books, books.branch(), supplier, "PI/2", "2026-12-02", "POSTED", "20");
        invoice(owner, books, books.branch(), supplier, "PI/3", "2026-12-03", "POSTED", "30");

        call(get(BASE + supplier + "/outstanding?asOf=2026-12-15&size=2&page=0"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totals.outstanding").value("60.0000"));
        call(get(BASE + supplier + "/outstanding?asOf=2026-12-15&size=2&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(1)).andExpect(jsonPath("$.bills[0].docNo").value("PI/3"))
                .andExpect(jsonPath("$.totals.outstanding").value("60.0000"));
        call(get(BASE + supplier + "/outstanding?size=2&page=9"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(0)).andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void validation() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "outvalid", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Valid Supplier");
        call(get(BASE + supplier + "/outstanding?asOf=2099-01-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_LEDGER_ASOF_INVALID"));
        call(get(BASE + supplier + "/outstanding?asOf=not-a-date"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/outstanding?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/outstanding?size=201"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/outstanding?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/outstanding?branchId=nope"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "not-a-uuid/outstanding"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void notFoundCasesPermissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "outa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "outb", "items-terms");
        Books books = books(a);
        UUID supplier = party(a, "SUPPLIER", "Tenant A Supplier");
        UUID customer = party(a, "CUSTOMER", "Synthetic Customer");
        invoice(a, books, books.branch(), supplier, "PI/1", "2026-04-10", "POSTED", "1000");

        for (UUID id : new UUID[] { UUID.randomUUID(), customer }) {
            call(get(BASE + id + "/outstanding"), a).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        }
        // Cross-tenant: tenant B gets the same 404 and never sees tenant A's bills.
        call(get(BASE + supplier + "/outstanding"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));

        // OW AC only: the ledger lets the auditor in, this payable view does not.
        mvc.perform(get(BASE + supplier + "/outstanding").header("Authorization", staffBearer(a, "ACCOUNTANT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totals.billed").value("1000.0000"));
        for (String role : new String[] { "AUDITOR", "BRANCH_MANAGER", "INVENTORY_MANAGER", "BILLING_OPERATOR", "PHARMACIST" }) {
            mvc.perform(get(BASE + supplier + "/outstanding").header("Authorization", staffBearer(a, role)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(BASE + supplier + "/outstanding")).andExpect(status().isUnauthorized());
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

    private void opening(SignedUp who, UUID party, String amount, String side) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set opening_balance = ?::numeric, opening_side = ? where id = ?", amount, side, party));
    }

    private void creditDays(SignedUp who, UUID party, int days) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set credit_days = ? where id = ?", days, party));
    }

    /** A header-only invoice: the ledger reads the grand total. */
    private void invoice(SignedUp who, Books books, UUID branch, UUID supplier, String docNo, String date, String status,
            String grand) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                    supplier_invoice_no, supplier_invoice_date, status, taxable_total, grand_total, posted_at,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric, ?::numeric, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.fy(), docNo, date, supplier, "S-" + docNo, date, status,
                grand, grand, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now())));
    }

    private void debitNote(SignedUp who, Books books, UUID branch, UUID supplier, String docNo, String date,
            String status, String grand) {
        boolean posted = "POSTED".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_debit_note (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, status,
                    taxable_total, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.fy(), docNo, date, supplier, status, grand, grand,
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
