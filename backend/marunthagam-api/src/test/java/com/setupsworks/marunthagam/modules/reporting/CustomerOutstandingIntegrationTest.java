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
 * Customer outstanding (/masters/customers/[id]/outstanding, PTY-06 + ACC-09) on PostgreSQL 17: open invoices after
 * credit notes and the opening balance are applied oldest first, due dates from the customer's credit days, ageing
 * buckets and their boundaries, the as-of date, branch filter, drafts / cancelled / walk-in / refunded never counted,
 * the total equals the customer ledger's closing balance, a merged customer, validation, 404 for unknown / supplier /
 * doctor / another tenant's customer, permissions (OWNER and ACCOUNTANT). Documents are inserted directly because
 * nothing posts them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CustomerOutstandingIntegrationTest {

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
    void openInvoicesAfterCreditNotesFifoBucketsAndLedgerConsistency() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "coutmain", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "RETAILER", "Alpha Medicals");
        UUID other = party(owner, "CUSTOMER", "Beta Customer");
        creditDays(owner, customer, 30);
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-07-01", "POSTED", "400"); // due 07-31: 137 days late
        invoice(owner, books, books.branch(), customer, "INV/2", "2026-11-01", "POSTED", "200"); // due 12-01: 14 days late
        invoice(owner, books, books.branch(), customer, "INV/3", "2026-12-10", "POSTED", "100"); // due 01-09: not yet due
        invoice(owner, books, books.branch(), customer, "INV/4", "2026-06-01", "POSTED", "50");  // due 07-01: cleared by CN/1
        invoice(owner, books, books.branch(), customer, "INV/5", "2026-06-01", "CANCELLED", "999");
        invoice(owner, books, books.branch(), customer, "INV/6", "2026-06-02", "DRAFT", "888");
        invoice(owner, books, books.branch(), null, "INV/7", "2026-06-02", "POSTED", "777"); // walk-in
        invoice(owner, books, books.branch(), other, "INV/8", "2026-06-03", "POSTED", "9000");
        creditNote(owner, books, books.branch(), customer, "CN/1", "2026-12-01", "POSTED", "ADJUST_OUTSTANDING", "200"); // 50 + 150 of INV/1
        creditNote(owner, books, books.branch(), customer, "CN/2", "2026-12-02", "DRAFT", null, "70");
        creditNote(owner, books, books.branch(), customer, "CN/3", "2026-12-03", "CANCELLED", "ADJUST_OUTSTANDING", "60");
        creditNote(owner, books, books.branch(), customer, "CN/4", "2026-12-04", "POSTED", "REFUND", "25");

        call(get(BASE + customer + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.name").value("Alpha Medicals"))
                .andExpect(jsonPath("$.customer.type").value("RETAILER"))
                .andExpect(jsonPath("$.customer.creditDays").value(30))
                .andExpect(jsonPath("$.customer.mergedIntoId").doesNotExist())
                .andExpect(jsonPath("$.asOf").value("2026-12-15"))
                .andExpect(jsonPath("$.basis").value("INVOICE_DATE_PLUS_CREDIT_DAYS"))
                .andExpect(jsonPath("$.openingRecorded").value(false))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.invoices.length()").value(3))
                .andExpect(jsonPath("$.invoices[0].docNo").value("INV/1"))
                .andExpect(jsonPath("$.invoices[0].dueDate").value("2026-07-31"))
                .andExpect(jsonPath("$.invoices[0].invoiceAmount").value("400.0000"))
                .andExpect(jsonPath("$.invoices[0].settledByCreditNotes").value("150.0000"))
                .andExpect(jsonPath("$.invoices[0].openAmount").value("250.0000"))
                .andExpect(jsonPath("$.invoices[0].daysOverdue").value(137))
                .andExpect(jsonPath("$.invoices[0].bucketLabel").value("Over 90 days"))
                .andExpect(jsonPath("$.invoices[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.invoices[1].docNo").value("INV/2"))
                .andExpect(jsonPath("$.invoices[1].settledByCreditNotes").value("0.0000"))
                .andExpect(jsonPath("$.invoices[1].daysOverdue").value(14))
                .andExpect(jsonPath("$.invoices[1].bucketLabel").value("1 to 30 days"))
                .andExpect(jsonPath("$.invoices[2].docNo").value("INV/3"))
                .andExpect(jsonPath("$.invoices[2].daysOverdue").value(0))
                .andExpect(jsonPath("$.invoices[2].bucketLabel").value("Not yet due"))
                .andExpect(jsonPath("$.totals.invoiced").value("750.0000"))
                .andExpect(jsonPath("$.totals.creditNotes").value("200.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("550.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("DR"))
                .andExpect(jsonPath("$.totals.overdue").value("450.0000"))
                .andExpect(jsonPath("$.totals.overdueCount").value(2))
                .andExpect(jsonPath("$.totals.notYetDue").value("100.0000"))
                .andExpect(jsonPath("$.totals.unappliedCredit").value("0.0000"))
                .andExpect(jsonPath("$.ageing.buckets.length()").value(5))
                .andExpect(jsonPath("$.ageing.buckets[0].amount").value("100.0000"))
                .andExpect(jsonPath("$.ageing.buckets[1].amount").value("200.0000"))
                .andExpect(jsonPath("$.ageing.buckets[2].amount").value("0.0000"))
                .andExpect(jsonPath("$.ageing.buckets[3].amount").value("0.0000"))
                .andExpect(jsonPath("$.ageing.buckets[4].amount").value("250.0000"))
                .andExpect(jsonPath("$.ageing.total").value("550.0000"))
                .andExpect(jsonPath("$.branches.length()").value(1))
                .andExpect(jsonPath("$.notes[0]").value(org.hamcrest.Matchers.containsString("money paid when the bill was made")));
        // The outstanding equals the customer ledger's closing balance for the same date, to four places.
        call(get(BASE + customer + "/ledger?to=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.outstanding").value("550.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("DR"))
                .andExpect(jsonPath("$.totals.invoiced").value("750.0000"))
                .andExpect(jsonPath("$.totals.creditNotes").value("200.0000"));
        // An earlier as-of date leaves later documents out: INV/1 and INV/4 only, CN/1 not yet raised; oldest due first.
        call(get(BASE + customer + "/outstanding?asOf=2026-08-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.invoices[0].docNo").value("INV/4"))
                .andExpect(jsonPath("$.invoices[0].daysOverdue").value(45))
                .andExpect(jsonPath("$.invoices[0].bucketLabel").value("31 to 60 days"))
                .andExpect(jsonPath("$.invoices[1].docNo").value("INV/1"))
                .andExpect(jsonPath("$.invoices[1].openAmount").value("400.0000"))
                .andExpect(jsonPath("$.invoices[1].daysOverdue").value(15))
                .andExpect(jsonPath("$.totals.outstanding").value("450.0000"))
                .andExpect(jsonPath("$.totals.creditNotes").value("0.0000"))
                .andExpect(jsonPath("$.ageing.buckets[1].amount").value("400.0000"))
                .andExpect(jsonPath("$.ageing.buckets[2].amount").value("50.0000"));
        call(get(BASE + customer + "/ledger?to=2026-08-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.outstanding").value("450.0000"));
    }

    @Test
    void bucketBoundariesAndNoCreditDaysUsesTheInvoiceDate() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "coutbound", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "CUSTOMER", "Boundary Customer");
        // No credit days recorded: due = invoice date. Days late as of 2026-12-15: 0, 1, 30, 31, 60, 61, 90, 91.
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-12-15", "POSTED", "1");
        invoice(owner, books, books.branch(), customer, "INV/2", "2026-12-14", "POSTED", "2");
        invoice(owner, books, books.branch(), customer, "INV/3", "2026-11-15", "POSTED", "4");
        invoice(owner, books, books.branch(), customer, "INV/4", "2026-11-14", "POSTED", "8");
        invoice(owner, books, books.branch(), customer, "INV/5", "2026-10-16", "POSTED", "16");
        invoice(owner, books, books.branch(), customer, "INV/6", "2026-10-15", "POSTED", "32");
        invoice(owner, books, books.branch(), customer, "INV/7", "2026-09-16", "POSTED", "64");
        invoice(owner, books, books.branch(), customer, "INV/8", "2026-09-15", "POSTED", "128");
        // A document dated after the as-of date never counts.
        invoice(owner, books, books.branch(), customer, "INV/9", "2026-12-16", "POSTED", "1000");

        call(get(BASE + customer + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.basis").value("INVOICE_DATE"))
                .andExpect(jsonPath("$.customer.creditDays").doesNotExist())
                .andExpect(jsonPath("$.ageing.buckets[0].amount").value("1.0000"))
                .andExpect(jsonPath("$.ageing.buckets[1].amount").value("6.0000"))
                .andExpect(jsonPath("$.ageing.buckets[2].amount").value("24.0000"))
                .andExpect(jsonPath("$.ageing.buckets[3].amount").value("96.0000"))
                .andExpect(jsonPath("$.ageing.buckets[4].amount").value("128.0000"))
                .andExpect(jsonPath("$.ageing.buckets[4].label").value("Over 90 days"))
                .andExpect(jsonPath("$.ageing.total").value("255.0000"))
                .andExpect(jsonPath("$.totals.overdue").value("254.0000"))
                .andExpect(jsonPath("$.totals.notYetDue").value("1.0000"))
                .andExpect(jsonPath("$.invoices[7].docNo").value("INV/1"))
                .andExpect(jsonPath("$.invoices[0].docNo").value("INV/8"))
                .andExpect(jsonPath("$.invoices[0].daysOverdue").value(91))
                .andExpect(jsonPath("$.invoices[6].daysOverdue").value(1));
        call(get(BASE + customer + "/outstanding?asOf=2026-12-15&size=3&page=2"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoices.length()").value(2)).andExpect(jsonPath("$.totalItems").value(8))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.ageing.total").value("255.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("255.0000"));
    }

    @Test
    void openingBalanceIsSettledFifoWithCreditNotes() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "coutopen", "items-terms");
        Books books = books(owner);
        UUID dr = party(owner, "CUSTOMER", "Dr Opening");
        UUID cr = party(owner, "CUSTOMER", "Cr Opening");
        UUID advance = party(owner, "CUSTOMER", "Big Advance");
        UUID settled = party(owner, "CUSTOMER", "Fully Credited");
        creditDays(owner, dr, 0);
        opening(owner, dr, "250", "DR");
        invoice(owner, books, books.branch(), dr, "INV/1", "2026-12-10", "POSTED", "100");
        creditNote(owner, books, books.branch(), dr, "CN/1", "2026-12-11", "POSTED", "ADJUST_OUTSTANDING", "120");
        // Dr opening is the oldest amount: the credit note clears 120 of it, the invoice is untouched.
        call(get(BASE + dr + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingRecorded").value(true))
                .andExpect(jsonPath("$.openingBalance.amount").value("250.0000"))
                .andExpect(jsonPath("$.openingBalance.side").value("DR"))
                .andExpect(jsonPath("$.openingStillOpen").value("130.0000"))
                .andExpect(jsonPath("$.invoices.length()").value(1))
                .andExpect(jsonPath("$.invoices[0].openAmount").value("100.0000"))
                .andExpect(jsonPath("$.invoices[0].settledByCreditNotes").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("230.0000"))
                .andExpect(jsonPath("$.ageing.buckets[1].amount").value("100.0000"))
                .andExpect(jsonPath("$.ageing.buckets[4].amount").value("130.0000"))
                .andExpect(jsonPath("$.ageing.total").value("230.0000"))
                .andExpect(jsonPath("$.notes[?(@ =~ /.*no date.*/)]").isNotEmpty());
        call(get(BASE + dr + "/ledger?to=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.outstanding").value("230.0000"));

        // A Cr opening balance is a credit: it clears the oldest invoice first.
        opening(owner, cr, "500", "CR");
        invoice(owner, books, books.branch(), cr, "INV/2", "2026-10-01", "POSTED", "1000");
        invoice(owner, books, books.branch(), cr, "INV/3", "2026-11-01", "POSTED", "300");
        call(get(BASE + cr + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.side").value("CR"))
                .andExpect(jsonPath("$.openingStillOpen").value("0.0000"))
                .andExpect(jsonPath("$.invoices[0].docNo").value("INV/2"))
                .andExpect(jsonPath("$.invoices[0].openAmount").value("500.0000"))
                .andExpect(jsonPath("$.invoices[0].settledByCreditNotes").value("500.0000"))
                .andExpect(jsonPath("$.invoices[1].openAmount").value("300.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("800.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("DR"))
                .andExpect(jsonPath("$.notes[?(@ =~ /.*is Cr.*/)]").isNotEmpty());
        call(get(BASE + cr + "/ledger?to=2026-12-15"), owner)
                .andExpect(jsonPath("$.totals.outstanding").value("800.0000"));

        // Credit larger than everything owed: nothing open, the balance is Cr, the rest is unapplied.
        opening(owner, advance, "5000", "CR");
        invoice(owner, books, books.branch(), advance, "INV/4", "2026-10-01", "POSTED", "1000");
        call(get(BASE + advance + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoices.length()").value(0)).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value("4000.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("CR"))
                .andExpect(jsonPath("$.totals.unappliedCredit").value("4000.0000"))
                .andExpect(jsonPath("$.totals.overdue").value("0.0000"))
                .andExpect(jsonPath("$.ageing.total").value("0.0000"));
        call(get(BASE + advance + "/ledger?to=2026-12-15"), owner)
                .andExpect(jsonPath("$.totals.outstanding").value("4000.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("CR"));

        // An invoice fully cleared by a credit note is not listed and the customer is NIL.
        invoice(owner, books, books.branch(), settled, "INV/5", "2026-10-01", "POSTED", "100");
        creditNote(owner, books, books.branch(), settled, "CN/2", "2026-10-02", "POSTED", "CARRY_FORWARD", "100");
        call(get(BASE + settled + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoices.length()").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("NIL"));
    }

    @Test
    void branchFilterNarrowsInvoicesAndLeavesTheOpeningBalanceOut() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "coutbranch", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books, "Second shop", "SECOND");
        UUID customer = party(owner, "RETAILER", "Two Branch Customer");
        creditDays(owner, customer, 0);
        opening(owner, customer, "100", "DR");
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-10-01", "POSTED", "1000");
        invoice(owner, books, second, customer, "INV/2", "2026-11-01", "POSTED", "2000");
        creditNote(owner, books, second, customer, "CN/1", "2026-12-01", "POSTED", "ADJUST_OUTSTANDING", "300");

        call(get(BASE + customer + "/outstanding?asOf=2026-12-15&branchId=" + second), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.side").value("NIL"))
                .andExpect(jsonPath("$.openingStillOpen").value("0.0000"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.invoices[0].docNo").value("INV/2"))
                .andExpect(jsonPath("$.invoices[0].openAmount").value("1700.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("1700.0000"))
                .andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.notes[?(@ =~ /.*not to a branch.*/)]").isNotEmpty());
        call(get(BASE + customer + "/ledger?to=2026-12-15&branchId=" + second), owner)
                .andExpect(jsonPath("$.totals.outstanding").value("1700.0000"));
        call(get(BASE + customer + "/outstanding?asOf=2026-12-15"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totals.outstanding").value("2800.0000"));
        call(get(BASE + customer + "/outstanding?asOf=2026-12-15&branchId=" + UUID.randomUUID()), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value("0.0000"));
    }

    @Test
    void mergedCustomerShowsNoInvoicesAndEmptyCustomerIsZero() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "coutmerge", "items-terms");
        Books books = books(owner);
        UUID survivor = party(owner, "CUSTOMER", "Survivor Customer");
        UUID gone = party(owner, "CUSTOMER", "Duplicate Customer");
        UUID quiet = party(owner, "CUSTOMER", "Quiet Customer");
        invoice(owner, books, books.branch(), survivor, "INV/1", "2026-04-10", "POSTED", "1000"); // re-pointed by the merge
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party set is_active = false, merged_into_id = ?, merged_at = now() where id = ?", survivor, gone));

        call(get(BASE + gone + "/outstanding"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.mergedIntoId").value(survivor.toString()))
                .andExpect(jsonPath("$.customer.mergedIntoName").value("Survivor Customer"))
                .andExpect(jsonPath("$.invoices.length()").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value("0.0000"));
        call(get(BASE + survivor + "/outstanding"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoices.length()").value(1));
        call(get(BASE + quiet + "/outstanding"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoices.length()").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.totals.outstandingSide").value("NIL"))
                .andExpect(jsonPath("$.branches.length()").value(0));
    }

    @Test
    void validation() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "coutvalid", "items-terms");
        UUID customer = party(owner, "CUSTOMER", "Valid Customer");
        call(get(BASE + customer + "/outstanding?asOf=2099-01-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_LEDGER_ASOF_INVALID"));
        call(get(BASE + customer + "/outstanding?asOf=not-a-date"), owner).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/outstanding?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/outstanding?size=201"), owner).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/outstanding?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/outstanding?branchId=nope"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "not-a-uuid/outstanding"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void notFoundCasesPermissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "couta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "coutb", "items-terms");
        Books books = books(a);
        UUID customer = party(a, "CUSTOMER", "Tenant A Customer");
        UUID supplier = party(a, "SUPPLIER", "Synthetic Supplier");
        UUID doctor = party(a, "DOCTOR", "Dr Synthetic");
        invoice(a, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "1000");

        for (UUID id : new UUID[] { UUID.randomUUID(), supplier, doctor }) {
            call(get(BASE + id + "/outstanding"), a).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));
        }
        // Cross-tenant: tenant B gets the same 404 and never sees tenant A's documents.
        call(get(BASE + customer + "/outstanding"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));

        mvc.perform(get(BASE + customer + "/outstanding").header("Authorization", staffBearer(a, "ACCOUNTANT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totals.invoiced").value("1000.0000"));
        for (String role : new String[] { "AUDITOR", "BRANCH_MANAGER", "INVENTORY_MANAGER", "BILLING_OPERATOR", "PHARMACIST" }) {
            mvc.perform(get(BASE + customer + "/outstanding").header("Authorization", staffBearer(a, role)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(BASE + customer + "/outstanding")).andExpect(status().isUnauthorized());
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
