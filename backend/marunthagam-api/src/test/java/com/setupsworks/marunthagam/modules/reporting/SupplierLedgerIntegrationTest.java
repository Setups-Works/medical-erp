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
 * Supplier ledger (/masters/suppliers/[id]/ledger, PTY-06) on PostgreSQL 17: entries with a running balance that is
 * right on every page, debit notes reducing the balance, drafts / reversed / cancelled never counted, opening
 * balance, period and branch filters, ageing (credit days, FIFO), validation, 404 for unknown / customer / another
 * tenant's supplier, permissions. Documents are inserted directly because nothing creates them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SupplierLedgerIntegrationTest {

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
    void runningBalanceDebitNotesAndWhatNeverCounts() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ledgmain", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID other = party(owner, "SUPPLIER", "Beta Pharma");
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-04-10", "POSTED", "1000");
        invoice(owner, books, books.branch(), supplier, "PI/2", "2026-05-20", "POSTED", "2000");
        invoice(owner, books, books.branch(), supplier, "PI/3", "2026-06-01", "REVERSED", "500");
        invoice(owner, books, books.branch(), supplier, "PI/4", "2026-06-02", "DRAFT", "700");
        invoice(owner, books, books.branch(), other, "PI/5", "2026-06-03", "POSTED", "9000");
        debitNote(owner, books, books.branch(), supplier, "DN/1", "2026-06-01", "POSTED", "300");
        debitNote(owner, books, books.branch(), supplier, "DN/2", "2026-06-02", "DRAFT", "50");
        debitNote(owner, books, books.branch(), supplier, "DN/3", "2026-06-03", "CANCELLED", "40");

        call(get(BASE + supplier + "/ledger?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.openingRecorded").value(false))
                .andExpect(jsonPath("$.openingBalance.amount").value("0.0000"))
                .andExpect(jsonPath("$.openingBalance.side").value("NIL"))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[0].docNo").value("PI/1"))
                .andExpect(jsonPath("$.entries[0].docType").value("PURCHASE_INVOICE"))
                .andExpect(jsonPath("$.entries[0].credit").value("1000.0000"))
                .andExpect(jsonPath("$.entries[0].debit").value("0.0000"))
                .andExpect(jsonPath("$.entries[0].balance").value("1000.0000"))
                .andExpect(jsonPath("$.entries[0].balanceSide").value("CR"))
                .andExpect(jsonPath("$.entries[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.entries[1].docNo").value("PI/2"))
                .andExpect(jsonPath("$.entries[1].balance").value("3000.0000"))
                .andExpect(jsonPath("$.entries[2].docNo").value("DN/1"))
                .andExpect(jsonPath("$.entries[2].docType").value("DEBIT_NOTE"))
                .andExpect(jsonPath("$.entries[2].debit").value("300.0000"))
                .andExpect(jsonPath("$.entries[2].balance").value("2700.0000"))
                .andExpect(jsonPath("$.totals.billed").value("3000.0000"))
                .andExpect(jsonPath("$.totals.debitNotes").value("300.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("2700.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("CR"))
                .andExpect(jsonPath("$.notes[0]").value(org.hamcrest.Matchers.containsString("Payments recorded on the Payments page are included")))
                .andExpect(jsonPath("$.branches.length()").value(1));
    }

    @Test
    void runningBalanceIsRightOnEveryPage() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ledgpage", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Paged Supplier");
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-04-10", "POSTED", "1000");
        invoice(owner, books, books.branch(), supplier, "PI/2", "2026-05-20", "POSTED", "2000");
        debitNote(owner, books, books.branch(), supplier, "DN/1", "2026-06-01", "POSTED", "300");

        call(get(BASE + supplier + "/ledger?size=2&page=0"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.entries[1].balance").value("3000.0000"));
        // The second page starts from the first page's closing balance, not from zero.
        call(get(BASE + supplier + "/ledger?size=2&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].docNo").value("DN/1"))
                .andExpect(jsonPath("$.entries[0].balance").value("2700.0000"))
                // totals and ageing are of the whole statement, not the page
                .andExpect(jsonPath("$.totals.billed").value("3000.0000"));
        call(get(BASE + supplier + "/ledger?size=2&page=9"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void periodCarriesEarlierDocumentsAsTheOpeningBalance() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ledgperiod", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Period Supplier");
        opening(owner, supplier, "250", "CR");
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-04-10", "POSTED", "1000");
        invoice(owner, books, books.branch(), supplier, "PI/2", "2026-05-20", "POSTED", "2000");
        debitNote(owner, books, books.branch(), supplier, "DN/1", "2026-06-01", "POSTED", "300");

        call(get(BASE + supplier + "/ledger?from=2026-05-01&to=2026-05-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingRecorded").value(true))
                .andExpect(jsonPath("$.openingBalance.amount").value("1250.0000"))
                .andExpect(jsonPath("$.openingBalance.side").value("CR"))
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].balance").value("3250.0000"))
                .andExpect(jsonPath("$.totals.billed").value("2000.0000"))
                .andExpect(jsonPath("$.totals.debitNotes").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("3250.0000"));
        // No dates: the supplier's own opening balance starts the statement.
        call(get(BASE + supplier + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.amount").value("250.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("2950.0000"));
    }

    @Test
    void debitOpeningAndBalanceThatTurnsDebit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ledgdr", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Advance Supplier");
        opening(owner, supplier, "5000", "DR");
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-04-10", "POSTED", "1000");

        call(get(BASE + supplier + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.side").value("DR"))
                .andExpect(jsonPath("$.entries[0].balance").value("4000.0000"))
                .andExpect(jsonPath("$.entries[0].balanceSide").value("DR"))
                .andExpect(jsonPath("$.totals.outstanding").value("4000.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("DR"))
                .andExpect(jsonPath("$.ageing.total").value("0.0000"))
                .andExpect(jsonPath("$.ageing.unappliedCredit").value("4000.0000"));
    }

    @Test
    void branchFilterNarrowsEntriesAndLeavesTheOpeningBalanceOut() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ledgbranch", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books, "Second shop", "SECOND");
        UUID supplier = party(owner, "SUPPLIER", "Two Branch Supplier");
        opening(owner, supplier, "100", "CR");
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-04-10", "POSTED", "1000");
        invoice(owner, books, second, supplier, "PI/2", "2026-05-20", "POSTED", "2000");
        debitNote(owner, books, second, supplier, "DN/1", "2026-06-01", "POSTED", "300");

        call(get(BASE + supplier + "/ledger?branchId=" + second), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.side").value("NIL"))
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.entries[0].docNo").value("PI/2"))
                .andExpect(jsonPath("$.entries[1].balance").value("1700.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("1700.0000"))
                // the choices still list both branches
                .andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.branches[0].name").value("Main shop"))
                .andExpect(jsonPath("$.notes[?(@ =~ /.*not to a branch.*/)]").isNotEmpty());
        call(get(BASE + supplier + "/ledger?branchId=" + UUID.randomUUID()), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.totals.outstanding").value("0.0000"));
    }

    @Test
    void ageingUsesCreditDaysAndAppliesDebitNotesToTheOldestFirst() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ledgage", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Credit Supplier");
        creditDays(owner, supplier, 30);
        invoice(owner, books, books.branch(), supplier, "PI/1", "2026-07-01", "POSTED", "400"); // due 07-31: 137 days late
        invoice(owner, books, books.branch(), supplier, "PI/2", "2026-11-01", "POSTED", "200"); // due 12-01: 14 days late
        invoice(owner, books, books.branch(), supplier, "PI/3", "2026-12-10", "POSTED", "100"); // due 01-09: not yet due
        debitNote(owner, books, books.branch(), supplier, "DN/1", "2026-12-01", "POSTED", "150");

        call(get(BASE + supplier + "/ledger?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.ageing.asOf").value("2026-12-15"))
                .andExpect(jsonPath("$.ageing.basis").value("INVOICE_DATE_PLUS_CREDIT_DAYS"))
                .andExpect(jsonPath("$.ageing.creditDays").value(30))
                .andExpect(jsonPath("$.ageing.buckets.length()").value(5))
                .andExpect(jsonPath("$.ageing.buckets[0].label").value("Not yet due"))
                .andExpect(jsonPath("$.ageing.buckets[0].amount").value("100.0000"))
                .andExpect(jsonPath("$.ageing.buckets[1].label").value("1 to 30 days"))
                .andExpect(jsonPath("$.ageing.buckets[1].amount").value("200.0000"))
                .andExpect(jsonPath("$.ageing.buckets[2].amount").value("0.0000"))
                .andExpect(jsonPath("$.ageing.buckets[3].amount").value("0.0000"))
                .andExpect(jsonPath("$.ageing.buckets[4].label").value("Over 90 days"))
                .andExpect(jsonPath("$.ageing.buckets[4].fromDays").value(91))
                .andExpect(jsonPath("$.ageing.buckets[4].amount").value("250.0000")) // 400 less the 150 note
                .andExpect(jsonPath("$.ageing.total").value("550.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("550.0000"));
        // An earlier as-of date leaves later documents out of the ageing.
        call(get(BASE + supplier + "/ledger?asOf=2026-08-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.ageing.buckets[1].amount").value("400.0000"))
                .andExpect(jsonPath("$.ageing.total").value("400.0000"));

        UUID noTerms = party(owner, "SUPPLIER", "No Terms Supplier");
        invoice(owner, books, books.branch(), noTerms, "PI/9", "2026-12-01", "POSTED", "10");
        call(get(BASE + noTerms + "/ledger?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.ageing.basis").value("INVOICE_DATE"))
                .andExpect(jsonPath("$.ageing.creditDays").doesNotExist())
                .andExpect(jsonPath("$.ageing.buckets[1].amount").value("10.0000"));
    }

    @Test
    void emptySupplierIsZeroNotAnError() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ledgempty", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Quiet Supplier");
        call(get(BASE + supplier + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.totals.billed").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("NIL"))
                .andExpect(jsonPath("$.ageing.total").value("0.0000"))
                .andExpect(jsonPath("$.branches.length()").value(0));
    }

    @Test
    void validation() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ledgvalid", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Valid Supplier");
        call(get(BASE + supplier + "/ledger?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_LEDGER_RANGE_INVALID"));
        call(get(BASE + supplier + "/ledger?from=2020-01-01&to=2026-12-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_LEDGER_RANGE_TOO_LONG"));
        call(get(BASE + supplier + "/ledger?asOf=2099-01-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_LEDGER_ASOF_INVALID"));
        call(get(BASE + supplier + "/ledger?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/ledger?size=201"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/ledger?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/ledger?from=not-a-date"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/ledger?branchId=nope"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "not-a-uuid/ledger"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void notFoundCasesPermissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ledga", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ledgb", "items-terms");
        Books books = books(a);
        UUID supplier = party(a, "SUPPLIER", "Tenant A Supplier");
        UUID customer = party(a, "CUSTOMER", "Synthetic Customer");
        invoice(a, books, books.branch(), supplier, "PI/1", "2026-04-10", "POSTED", "1000");

        for (UUID id : new UUID[] { UUID.randomUUID(), customer }) {
            call(get(BASE + id + "/ledger"), a).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        }
        // Cross-tenant: tenant B gets the same 404 and never sees tenant A's documents.
        call(get(BASE + supplier + "/ledger"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));

        for (String role : new String[] { "ACCOUNTANT", "AUDITOR" }) {
            mvc.perform(get(BASE + supplier + "/ledger").header("Authorization", staffBearer(a, role)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totals.billed").value("1000.0000"));
        }
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "BILLING_OPERATOR", "PHARMACIST" }) {
            mvc.perform(get(BASE + supplier + "/ledger").header("Authorization", staffBearer(a, role)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(BASE + supplier + "/ledger")).andExpect(status().isUnauthorized());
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
