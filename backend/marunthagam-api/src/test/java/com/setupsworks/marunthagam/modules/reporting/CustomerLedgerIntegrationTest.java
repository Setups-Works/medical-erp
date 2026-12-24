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
 * Customer ledger (/masters/customers/[id]/ledger, PTY-06) on PostgreSQL 17: posted invoices are debits and posted
 * credit notes credits with a running balance that is right on every page, drafts / cancelled / walk-in / refunded
 * never counted, opening balance, period and branch filters, a merged customer, validation, 404 for unknown / supplier /
 * another tenant's customer, permissions. Documents are inserted directly because nothing posts them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CustomerLedgerIntegrationTest {

    private static final String BASE = "/api/v1/customers/";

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
    void invoicesAreDebitsCreditNotesAreCreditsAndWhatNeverCounts() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cledgmain", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "RETAILER", "Alpha Medicals");
        UUID other = party(owner, "CUSTOMER", "Beta Customer");
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "1000");
        invoice(owner, books, books.branch(), customer, "INV/2", "2026-05-20", "POSTED", "2000.5");
        invoice(owner, books, books.branch(), customer, "INV/3", "2026-06-01", "CANCELLED", "500");
        invoice(owner, books, books.branch(), customer, "INV/4", "2026-06-02", "DRAFT", "700");
        invoice(owner, books, books.branch(), null, "INV/5", "2026-06-03", "POSTED", "50"); // walk-in
        invoice(owner, books, books.branch(), other, "INV/6", "2026-06-03", "POSTED", "9000");
        creditNote(owner, books, books.branch(), customer, "CN/1", "2026-06-01", "POSTED", "ADJUST_OUTSTANDING", "300");
        creditNote(owner, books, books.branch(), customer, "CN/2", "2026-06-02", "DRAFT", null, "50");
        creditNote(owner, books, books.branch(), customer, "CN/3", "2026-06-03", "CANCELLED", "ADJUST_OUTSTANDING", "40");
        creditNote(owner, books, books.branch(), customer, "CN/4", "2026-06-04", "POSTED", "REFUND", "25");
        creditNote(owner, books, books.branch(), customer, "CN/5", "2026-06-05", "POSTED", "CARRY_FORWARD", "10");

        call(get(BASE + customer + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.name").value("Alpha Medicals"))
                .andExpect(jsonPath("$.customer.type").value("RETAILER"))
                .andExpect(jsonPath("$.customer.mergedIntoId").doesNotExist())
                .andExpect(jsonPath("$.openingRecorded").value(false))
                .andExpect(jsonPath("$.openingBalance.amount").value("0.0000"))
                .andExpect(jsonPath("$.openingBalance.side").value("NIL"))
                .andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.entries[0].docNo").value("INV/1"))
                .andExpect(jsonPath("$.entries[0].docType").value("SALES_INVOICE"))
                .andExpect(jsonPath("$.entries[0].debit").value("1000.0000"))
                .andExpect(jsonPath("$.entries[0].credit").value("0.0000"))
                .andExpect(jsonPath("$.entries[0].balance").value("1000.0000"))
                .andExpect(jsonPath("$.entries[0].balanceSide").value("DR"))
                .andExpect(jsonPath("$.entries[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.entries[1].docNo").value("INV/2"))
                .andExpect(jsonPath("$.entries[1].balance").value("3000.5000"))
                .andExpect(jsonPath("$.entries[2].docNo").value("CN/1"))
                .andExpect(jsonPath("$.entries[2].docType").value("CREDIT_NOTE"))
                .andExpect(jsonPath("$.entries[2].credit").value("300.0000"))
                .andExpect(jsonPath("$.entries[2].balance").value("2700.5000"))
                .andExpect(jsonPath("$.entries[3].docNo").value("CN/5"))
                .andExpect(jsonPath("$.entries[3].balance").value("2690.5000"))
                .andExpect(jsonPath("$.totals.invoiced").value("3000.5000"))
                .andExpect(jsonPath("$.totals.creditNotes").value("310.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("2690.5000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("DR"))
                .andExpect(jsonPath("$.notes[0]").value(org.hamcrest.Matchers.containsString("money paid when the bill was made")))
                .andExpect(jsonPath("$.branches.length()").value(1));
    }

    @Test
    void runningBalanceIsRightOnEveryPage() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cledgpage", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "CUSTOMER", "Paged Customer");
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "1000");
        invoice(owner, books, books.branch(), customer, "INV/2", "2026-05-20", "POSTED", "2000");
        creditNote(owner, books, books.branch(), customer, "CN/1", "2026-06-01", "POSTED", "ADJUST_OUTSTANDING", "300");

        call(get(BASE + customer + "/ledger?size=2&page=0"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.entries[1].balance").value("3000.0000"));
        call(get(BASE + customer + "/ledger?size=2&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].docNo").value("CN/1"))
                .andExpect(jsonPath("$.entries[0].balance").value("2700.0000"))
                .andExpect(jsonPath("$.totals.invoiced").value("3000.0000"));
        call(get(BASE + customer + "/ledger?size=2&page=9"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void periodCarriesEarlierDocumentsAsTheOpeningBalance() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cledgperiod", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "RETAILER", "Period Customer");
        opening(owner, customer, "250", "DR");
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "1000");
        invoice(owner, books, books.branch(), customer, "INV/2", "2026-05-20", "POSTED", "2000");
        creditNote(owner, books, books.branch(), customer, "CN/1", "2026-06-01", "POSTED", "ADJUST_OUTSTANDING", "300");

        call(get(BASE + customer + "/ledger?from=2026-05-01&to=2026-05-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingRecorded").value(true))
                .andExpect(jsonPath("$.openingBalance.amount").value("1250.0000"))
                .andExpect(jsonPath("$.openingBalance.side").value("DR"))
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].balance").value("3250.0000"))
                .andExpect(jsonPath("$.totals.invoiced").value("2000.0000"))
                .andExpect(jsonPath("$.totals.creditNotes").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("3250.0000"));
        // Closing = opening + debits - credits over the whole statement, to four places.
        call(get(BASE + customer + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.amount").value("250.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("2950.0000"));
        // A period after everything: nothing listed, everything brought forward.
        call(get(BASE + customer + "/ledger?from=2026-07-01&to=2026-07-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0))
                .andExpect(jsonPath("$.openingBalance.amount").value("2950.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("2950.0000"));
    }

    @Test
    void creditOpeningAndBalanceThatTurnsCredit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cledgcr", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "CUSTOMER", "Advance Customer");
        opening(owner, customer, "5000", "CR");
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "1000");

        call(get(BASE + customer + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.side").value("CR"))
                .andExpect(jsonPath("$.entries[0].balance").value("4000.0000"))
                .andExpect(jsonPath("$.entries[0].balanceSide").value("CR"))
                .andExpect(jsonPath("$.totals.outstanding").value("4000.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("CR"));
    }

    @Test
    void branchFilterNarrowsEntriesAndLeavesTheOpeningBalanceOut() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cledgbranch", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books, "Second shop", "SECOND");
        UUID customer = party(owner, "RETAILER", "Two Branch Customer");
        opening(owner, customer, "100", "DR");
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "1000");
        invoice(owner, books, second, customer, "INV/2", "2026-05-20", "POSTED", "2000");
        creditNote(owner, books, second, customer, "CN/1", "2026-06-01", "POSTED", "ADJUST_OUTSTANDING", "300");

        call(get(BASE + customer + "/ledger?branchId=" + second), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.side").value("NIL"))
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.entries[0].docNo").value("INV/2"))
                .andExpect(jsonPath("$.entries[1].balance").value("1700.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("1700.0000"))
                .andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.branches[0].name").value("Main shop"))
                .andExpect(jsonPath("$.notes[?(@ =~ /.*not to a branch.*/)]").isNotEmpty());
        call(get(BASE + customer + "/ledger?branchId=" + UUID.randomUUID()), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.totals.outstanding").value("0.0000"));
    }

    @Test
    void mergedCustomerShowsItsOwnEmptyLedgerWithANotice() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cledgmerge", "items-terms");
        Books books = books(owner);
        UUID survivor = party(owner, "CUSTOMER", "Survivor Customer");
        UUID gone = party(owner, "CUSTOMER", "Duplicate Customer");
        invoice(owner, books, books.branch(), survivor, "INV/1", "2026-04-10", "POSTED", "1000"); // re-pointed by the merge
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party set is_active = false, merged_into_id = ?, merged_at = now() where id = ?", survivor, gone));

        call(get(BASE + gone + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.name").value("Duplicate Customer"))
                .andExpect(jsonPath("$.customer.mergedIntoId").value(survivor.toString()))
                .andExpect(jsonPath("$.customer.mergedIntoName").value("Survivor Customer"))
                .andExpect(jsonPath("$.entries.length()").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value("0.0000"));
        call(get(BASE + survivor + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(1));
    }

    @Test
    void emptyCustomerIsZeroNotAnError() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cledgempty", "items-terms");
        UUID customer = party(owner, "CUSTOMER", "Quiet Customer");
        call(get(BASE + customer + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.totals.invoiced").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("NIL"))
                .andExpect(jsonPath("$.branches.length()").value(0));
    }

    @Test
    void validation() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cledgvalid", "items-terms");
        UUID customer = party(owner, "CUSTOMER", "Valid Customer");
        call(get(BASE + customer + "/ledger?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_LEDGER_RANGE_INVALID"));
        call(get(BASE + customer + "/ledger?from=2020-01-01&to=2026-12-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_LEDGER_RANGE_TOO_LONG"));
        call(get(BASE + customer + "/ledger?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/ledger?size=201"), owner).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/ledger?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/ledger?from=not-a-date"), owner).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/ledger?branchId=nope"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "not-a-uuid/ledger"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void notFoundCasesPermissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cledga", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "cledgb", "items-terms");
        Books books = books(a);
        UUID customer = party(a, "CUSTOMER", "Tenant A Customer");
        UUID supplier = party(a, "SUPPLIER", "Synthetic Supplier");
        invoice(a, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "1000");

        for (UUID id : new UUID[] { UUID.randomUUID(), supplier }) {
            call(get(BASE + id + "/ledger"), a).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));
        }
        // Cross-tenant: tenant B gets the same 404 and never sees tenant A's documents.
        call(get(BASE + customer + "/ledger"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));

        for (String role : new String[] { "ACCOUNTANT", "AUDITOR" }) {
            mvc.perform(get(BASE + customer + "/ledger").header("Authorization", staffBearer(a, role)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totals.invoiced").value("1000.0000"));
        }
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "BILLING_OPERATOR", "PHARMACIST" }) {
            mvc.perform(get(BASE + customer + "/ledger").header("Authorization", staffBearer(a, role)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(BASE + customer + "/ledger")).andExpect(status().isUnauthorized());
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
