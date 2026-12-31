package com.setupsworks.marunthagam.modules.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Customer history, "customer 360" (/crm/customers/[id], CRM-01) on PostgreSQL 17: header figures to four places,
 * bills and returns paging / date filter / branch scoping, the prescription section (hidden without the permission,
 * access events and audit when read, doctor counts, no patient data), outstanding equal to the outstanding endpoint,
 * the refill pattern (two or more purchase days, median gap, expected next, single purchases and the window), a merged
 * customer, 404s (unknown, retailer, supplier, doctor, another tenant) and 401 / 403. Documents are inserted directly
 * because nothing posts them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class CustomerHistoryIntegrationTest {

    private static final String PATH = "/api/v1/customers/{customerId}/history";
    private static final String BASE = "/api/v1/customers/";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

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

    private static String daysAgo(int n) {
        return LocalDate.now(IST).minusDays(n).toString();
    }

    @Test
    void summaryFiguresOutstandingAndRefillPattern() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "chmain", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "CUSTOMER", "Alpha Customer", "CUST-0001", "9876543210");
        UUID other = party(owner, "CUSTOMER", "Beta Customer", null, null);
        creditTerms(owner, customer, 15, "5000");
        UUID tablet = item(owner, "TAB1", "Tablet A");
        UUID syrup = item(owner, "SYR1", "Syrup B");
        UUID cream = item(owner, "CRM1", "Cream C");
        UUID old = item(owner, "OLD1", "Old D");

        // Tablet A on four different days (gaps 30, 31, 29 -> median 30); Syrup B twice; Cream C once; Old D twice but
        // one purchase is outside the twelve-month window, so it is bought once inside it.
        UUID i1 = invoice(owner, books, books.branch(), customer, "INV/1", daysAgo(120), "POSTED", "100", "Cash");
        UUID i2 = invoice(owner, books, books.branch(), customer, "INV/2", daysAgo(90), "POSTED", "200", "Credit");
        UUID i3 = invoice(owner, books, books.branch(), customer, "INV/3", daysAgo(59), "POSTED", "300", null);
        UUID i4 = invoice(owner, books, books.branch(), customer, "INV/4", daysAgo(30), "POSTED", "400.5", "UPI");
        UUID i5 = invoice(owner, books, books.branch(), customer, "INV/5", daysAgo(400), "POSTED", "50", null);
        invoice(owner, books, books.branch(), customer, "INV/6", daysAgo(10), "CANCELLED", "999", null);
        invoice(owner, books, books.branch(), customer, "INV/7", daysAgo(10), "DRAFT", "888", null);
        invoice(owner, books, books.branch(), null, "INV/8", daysAgo(10), "POSTED", "777", null); // walk-in
        UUID o1 = invoice(owner, books, books.branch(), other, "INV/9", daysAgo(10), "POSTED", "9000", null);
        line(owner, books.branch(), i1, 1, tablet, "Tablet A (old print)");
        line(owner, books.branch(), i2, 1, tablet, "Tablet A");
        line(owner, books.branch(), i3, 1, tablet, "Tablet A");
        line(owner, books.branch(), i4, 1, tablet, "Tablet A");
        line(owner, books.branch(), i4, 2, tablet, "Tablet A"); // same medicine twice on one bill: one purchase
        line(owner, books.branch(), i1, 2, syrup, "Syrup B");
        line(owner, books.branch(), i4, 3, syrup, "Syrup B");
        line(owner, books.branch(), i2, 2, cream, "Cream C");
        line(owner, books.branch(), i5, 1, old, "Old D");
        line(owner, books.branch(), i4, 4, old, "Old D");
        line(owner, books.branch(), o1, 1, tablet, "Tablet A"); // another customer's purchase never counts
        creditNote(owner, books, books.branch(), customer, "CN/1", daysAgo(20), "POSTED", "REFUND", "50");
        creditNote(owner, books, books.branch(), customer, "CN/2", daysAgo(15), "POSTED", "ADJUST_OUTSTANDING", "25.25");
        creditNote(owner, books, books.branch(), customer, "CN/3", daysAgo(14), "DRAFT", null, "70");
        creditNote(owner, books, books.branch(), customer, "CN/4", daysAgo(13), "CANCELLED", "ADJUST_OUTSTANDING", "60");

        call(get(PATH.replace("{customerId}", customer.toString()) + "/summary"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.name").value("Alpha Customer"))
                .andExpect(jsonPath("$.customer.code").value("CUST-0001"))
                .andExpect(jsonPath("$.customer.phone").value("9876543210"))
                .andExpect(jsonPath("$.customer.groupName").value("Regulars"))
                .andExpect(jsonPath("$.customer.creditDays").value(15))
                .andExpect(jsonPath("$.customer.creditLimit").value("5000.0000"))
                .andExpect(jsonPath("$.customer.mergedIntoId").doesNotExist())
                .andExpect(jsonPath("$.figures.billCount").value(5))
                .andExpect(jsonPath("$.figures.invoicedTotal").value("1050.5000"))
                .andExpect(jsonPath("$.figures.returnCount").value(2))
                .andExpect(jsonPath("$.figures.creditNotesTotal").value("75.2500"))
                .andExpect(jsonPath("$.figures.totalBilled").value("975.2500"))
                .andExpect(jsonPath("$.figures.averageBill").value("210.1000"))
                .andExpect(jsonPath("$.figures.firstPurchaseDate").value(daysAgo(400)))
                .andExpect(jsonPath("$.figures.lastPurchaseDate").value(daysAgo(30)))
                .andExpect(jsonPath("$.access.billsVisible").value(true))
                .andExpect(jsonPath("$.access.returnsVisible").value(true))
                .andExpect(jsonPath("$.access.prescriptionsVisible").value(true))
                .andExpect(jsonPath("$.access.outstandingVisible").value(true))
                .andExpect(jsonPath("$.access.branchLimited").value(false))
                // Refill: Tablet A (4 days, typical gap 30) then Syrup B (2 days); Cream C once and Old D once inside the window are out.
                .andExpect(jsonPath("$.refill.windowMonths").value(12))
                .andExpect(jsonPath("$.refill.minPurchases").value(2))
                .andExpect(jsonPath("$.refill.items.length()").value(2))
                .andExpect(jsonPath("$.refill.items[0].itemName").value("Tablet A"))
                .andExpect(jsonPath("$.refill.items[0].purchases").value(4))
                .andExpect(jsonPath("$.refill.items[0].lastPurchaseDate").value(daysAgo(30)))
                .andExpect(jsonPath("$.refill.items[0].typicalGapDays").value(30))
                .andExpect(jsonPath("$.refill.items[0].expectedNext").value(LocalDate.now(IST).minusDays(30).plusDays(30).toString()))
                .andExpect(jsonPath("$.refill.items[1].itemName").value("Syrup B"))
                .andExpect(jsonPath("$.refill.items[1].purchases").value(2))
                .andExpect(jsonPath("$.refill.items[1].typicalGapDays").value(90));

        // The outstanding card equals the outstanding endpoint (and so the ledger) to four places.
        String out = call(get(BASE + customer + "/outstanding"), owner).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        call(get(BASE + customer + "/history/summary"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.outstanding.amount").value(JsonPath.<String>read(out, "$.totals.outstanding")))
                .andExpect(jsonPath("$.outstanding.side").value(JsonPath.<String>read(out, "$.totals.outstandingSide")))
                .andExpect(jsonPath("$.outstanding.overdue").value(JsonPath.<String>read(out, "$.totals.overdue")))
                .andExpect(jsonPath("$.outstanding.asOf").value(JsonPath.<String>read(out, "$.asOf")));

        // Nothing for a customer with no bills.
        UUID quiet = party(owner, "CUSTOMER", "Quiet Customer", null, null);
        call(get(BASE + quiet + "/history/summary"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.figures.billCount").value(0))
                .andExpect(jsonPath("$.figures.totalBilled").value("0.0000"))
                .andExpect(jsonPath("$.figures.averageBill").value("0.0000"))
                .andExpect(jsonPath("$.figures.firstPurchaseDate").doesNotExist())
                .andExpect(jsonPath("$.refill.items.length()").value(0))
                .andExpect(jsonPath("$.outstanding.side").value("NIL"));
    }

    @Test
    void billsAndReturnsPagingDateFilterAndBranchScoping() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "chbills", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books, "Second shop", "SEC");
        UUID customer = party(owner, "CUSTOMER", "Paged Customer", null, null);
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "10", "Cash");
        invoice(owner, books, books.branch(), customer, "INV/2", "2026-05-10", "POSTED", "20", "Cash");
        invoice(owner, books, second, customer, "INV/3", "2026-06-10", "POSTED", "30", "Credit");
        invoice(owner, books, second, customer, "INV/4", "2026-07-10", "POSTED", "40", "Credit");
        invoice(owner, books, books.branch(), customer, "INV/5", "2026-08-10", "POSTED", "50", null);
        invoice(owner, books, books.branch(), customer, "INV/6", "2026-08-11", "DRAFT", "999", null);
        creditNote(owner, books, books.branch(), customer, "CN/1", "2026-05-20", "POSTED", "REFUND", "1.5");
        creditNote(owner, books, second, customer, "CN/2", "2026-06-20", "POSTED", "ADJUST_OUTSTANDING", "2.5");
        creditNote(owner, books, second, customer, "CN/3", "2026-07-20", "POSTED", "ADJUST_OUTSTANDING", "3");

        call(get(BASE + customer + "/history/bills?size=2"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].docNo").value("INV/5"))
                .andExpect(jsonPath("$.items[0].total").value("50.0000"))
                .andExpect(jsonPath("$.items[1].docNo").value("INV/4"))
                .andExpect(jsonPath("$.items[1].branchName").value("Second shop"))
                .andExpect(jsonPath("$.items[1].paymentMode").value("Credit"))
                .andExpect(jsonPath("$.totalItems").value(5)).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.filteredTotal").value("150.0000"));
        call(get(BASE + customer + "/history/bills?size=2&page=2"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].docNo").value("INV/1"));
        call(get(BASE + customer + "/history/bills?size=2&page=9"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalItems").value(5));
        // The date range is inclusive on both ends.
        call(get(BASE + customer + "/history/bills?from=2026-05-10&to=2026-07-10"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3)).andExpect(jsonPath("$.items[2].docNo").value("INV/2"))
                .andExpect(jsonPath("$.filteredTotal").value("90.0000"));
        call(get(BASE + customer + "/history/bills?from=2026-08-01"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));

        call(get(BASE + customer + "/history/returns"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].docNo").value("CN/3"))
                .andExpect(jsonPath("$.items[2].docNo").value("CN/1"))
                .andExpect(jsonPath("$.items[2].settleMode").value("REFUND"))
                .andExpect(jsonPath("$.filteredTotal").value("7.0000"));
        call(get(BASE + customer + "/history/returns?from=2026-06-01&to=2026-06-30&size=1"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].docNo").value("CN/2")).andExpect(jsonPath("$.filteredTotal").value("2.5000"));

        // A branch manager who works only at the second shop sees only that shop's documents and figures.
        String bm = staffBearer(owner, "BRANCH_MANAGER", second);
        mvc.perform(get(BASE + customer + "/history/bills").header("Authorization", bm)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].docNo").value("INV/4"))
                .andExpect(jsonPath("$.items[1].docNo").value("INV/3")).andExpect(jsonPath("$.filteredTotal").value("70.0000"));
        mvc.perform(get(BASE + customer + "/history/returns").header("Authorization", bm)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.filteredTotal").value("5.5000"));
        mvc.perform(get(BASE + customer + "/history/summary").header("Authorization", bm)).andExpect(status().isOk())
                .andExpect(jsonPath("$.figures.billCount").value(2)).andExpect(jsonPath("$.figures.invoicedTotal").value("70.0000"))
                .andExpect(jsonPath("$.figures.firstPurchaseDate").value("2026-06-10"))
                .andExpect(jsonPath("$.access.branchLimited").value(true))
                .andExpect(jsonPath("$.access.outstandingVisible").value(false))
                .andExpect(jsonPath("$.outstanding").doesNotExist());
        // An accountant may see outstanding amounts, but not when limited to one branch: the balance is account-wide.
        String accountant = staffBearer(owner, "ACCOUNTANT", second);
        mvc.perform(get(BASE + customer + "/history/summary").header("Authorization", accountant)).andExpect(status().isOk())
                .andExpect(jsonPath("$.access.outstandingVisible").value(false))
                .andExpect(jsonPath("$.outstanding").doesNotExist());
        // A person with no branch gets nothing at all rather than everything.
        String nobody = staffBearer(owner, "BILLING_OPERATOR", null);
        mvc.perform(get(BASE + customer + "/history/bills").header("Authorization", nobody)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void prescriptionsAreRestrictedLoggedAndShowPrescribers() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "chrx", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books, "Second shop", "SEC");
        UUID customer = party(owner, "CUSTOMER", "Rx Customer", null, null);
        UUID other = party(owner, "CUSTOMER", "Other Customer", null, null);
        UUID i1 = invoice(owner, books, books.branch(), customer, "INV/1", "2026-12-01", "POSTED", "10", null);
        UUID i2 = invoice(owner, books, books.branch(), customer, "INV/2", "2026-12-02", "POSTED", "10", null);
        UUID i3 = invoice(owner, books, second, customer, "INV/3", "2026-12-03", "POSTED", "10", null);
        UUID i4 = invoice(owner, books, books.branch(), customer, "INV/4", "2026-12-04", "POSTED", "10", null);
        UUID io = invoice(owner, books, books.branch(), other, "INV/5", "2026-12-05", "POSTED", "10", null);
        UUID doctorA = doctor(owner, "Dr Synthetic Alpha");
        UUID doctorB = doctor(owner, "Dr Synthetic Beta");
        UUID rx1 = capture(owner, books.branch(), i1, doctorA, "RX-1", "2026-12-01");
        UUID rx2 = capture(owner, books.branch(), i2, doctorA, "RX-2", "2026-12-02");
        UUID rx3 = capture(owner, second, i3, doctorB, "RX-3", "2026-12-03");
        UUID rx4 = capture(owner, books.branch(), i4, null, "RX-4", "2026-12-04");
        capture(owner, books.branch(), io, doctorB, "RX-OTHER", "2026-12-05"); // another customer's sale
        capture(owner, books.branch(), null, doctorB, "RX-UNLINKED", "2026-12-06"); // linked to no sale

        long eventsBefore = accessEvents(owner);
        // Summary and flags never read prescriptions: no access event, no audit entry.
        call(get(BASE + customer + "/history/summary"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.access.prescriptionsVisible").value(true));
        assertThat(accessEvents(owner)).isEqualTo(eventsBefore);

        // A purpose is required, from the same closed list as the prescription list.
        call(get(BASE + customer + "/history/prescriptions"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_ACCESS_PURPOSE_INVALID"));
        call(get(BASE + customer + "/history/prescriptions?purpose=CURIOSITY"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_ACCESS_PURPOSE_INVALID"));
        assertThat(accessEvents(owner)).isEqualTo(eventsBefore);

        call(get(BASE + customer + "/history/prescriptions?purpose=CUSTOMER_REQUEST&size=2"), owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("CUSTOMER_REQUEST"))
                .andExpect(jsonPath("$.totalItems").value(4)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].rxNumber").value("RX-4"))
                .andExpect(jsonPath("$.items[0].invoiceNumber").value("INV/4"))
                .andExpect(jsonPath("$.items[1].rxNumber").value("RX-3"))
                .andExpect(jsonPath("$.items[1].doctorName").value("Dr Synthetic Beta"))
                // Prescribers count every matching prescription, not only the page; RX-4 names none.
                .andExpect(jsonPath("$.doctors.length()").value(2))
                .andExpect(jsonPath("$.doctors[0].doctorName").value("Dr Synthetic Alpha"))
                .andExpect(jsonPath("$.doctors[0].prescriptions").value(2))
                .andExpect(jsonPath("$.doctors[1].doctorName").value("Dr Synthetic Beta"))
                .andExpect(jsonPath("$.doctors[1].prescriptions").value(1))
                .andExpect(jsonPath("$.withoutDoctor").value(1))
                // No patient field exists on the answer.
                .andExpect(jsonPath("$.items[0].patientName").doesNotExist())
                .andExpect(jsonPath("$.items[0].patientAddress").doesNotExist());
        // One access event and one audit entry per prescription shown, with the purpose and no patient data.
        assertThat(accessEvents(owner)).isEqualTo(eventsBefore + 2);
        assertThat(accessEventsFor(owner, rx4, "CUSTOMER_REQUEST")).isEqualTo(1);
        assertThat(accessEventsFor(owner, rx3, "CUSTOMER_REQUEST")).isEqualTo(1);
        assertThat(accessEventsFor(owner, rx1, "CUSTOMER_REQUEST")).isZero();
        assertThat(auditEntries(owner, rx4)).isEqualTo(1);
        assertThat(auditEntries(owner, rx1)).isZero();
        assertThat(auditText(owner)).doesNotContain("Synthetic Patient").doesNotContain("Rx Customer");

        call(get(BASE + customer + "/history/prescriptions?purpose=pharmacy_audit&page=1&size=2"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].rxNumber").value("RX-2"))
                .andExpect(jsonPath("$.items[1].rxNumber").value("RX-1"));
        assertThat(accessEventsFor(owner, rx1, "PHARMACY_AUDIT")).isEqualTo(1);
        assertThat(accessEventsFor(owner, rx2, "PHARMACY_AUDIT")).isEqualTo(1);

        // A pharmacist at the first branch only: the prescription from the second branch is left out, and the
        // prescriber counts follow it.
        String pharmacist = staffBearer(owner, "PHARMACIST", books.branch());
        mvc.perform(get(BASE + customer + "/history/prescriptions?purpose=DISPENSING").header("Authorization", pharmacist))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.doctors.length()").value(1))
                .andExpect(jsonPath("$.doctors[0].doctorName").value("Dr Synthetic Alpha"))
                .andExpect(jsonPath("$.withoutDoctor").value(1));
        assertThat(accessEventsFor(owner, rx3, "DISPENSING")).isZero();

        // Without the permission the section is absent from the summary and the endpoint is 403 (nothing is logged).
        String billing = staffBearer(owner, "BILLING_OPERATOR", books.branch());
        long events = accessEvents(owner);
        mvc.perform(get(BASE + customer + "/history/summary").header("Authorization", billing)).andExpect(status().isOk())
                .andExpect(jsonPath("$.access.prescriptionsVisible").value(false))
                .andExpect(jsonPath("$.access.billsVisible").value(true))
                .andExpect(jsonPath("$.figures.billCount").value(3)); // INV/3 is at the second shop
        mvc.perform(get(BASE + customer + "/history/prescriptions?purpose=DISPENSING").header("Authorization", billing))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(BASE + customer + "/history/bills").header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(get(BASE + customer + "/history/returns").header("Authorization", billing)).andExpect(status().isOk());
        assertThat(accessEvents(owner)).isEqualTo(events);
    }

    @Test
    void mergedCustomerAnswersWithTheNoticeAndNothingToList() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "chmerge", "items-terms");
        Books books = books(owner);
        UUID survivor = party(owner, "CUSTOMER", "Survivor Customer", null, null);
        UUID gone = party(owner, "CUSTOMER", "Duplicate Customer", null, null);
        invoice(owner, books, books.branch(), survivor, "INV/1", "2026-04-10", "POSTED", "1000", null);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party set is_active = false, merged_into_id = ?, merged_at = now() where id = ?", survivor, gone));

        call(get(BASE + gone + "/history/summary"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.mergedIntoId").value(survivor.toString()))
                .andExpect(jsonPath("$.customer.mergedIntoName").value("Survivor Customer"))
                .andExpect(jsonPath("$.figures.billCount").value(0))
                .andExpect(jsonPath("$.outstanding").doesNotExist())
                .andExpect(jsonPath("$.refill.items.length()").value(0));
        call(get(BASE + gone + "/history/bills"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedIntoId").value(survivor.toString())).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + gone + "/history/returns"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedIntoId").value(survivor.toString())).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + gone + "/history/prescriptions?purpose=DISPENSING"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedIntoId").value(survivor.toString())).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + gone + "/history/prescriptions"), owner).andExpect(status().isBadRequest());
        call(get(BASE + survivor + "/history/summary"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.figures.billCount").value(1));
    }

    @Test
    void validationNotFoundCasesPermissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "chna", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "chnb", "items-terms");
        Books books = books(a);
        UUID customer = party(a, "CUSTOMER", "Tenant A Customer", null, null);
        UUID retailer = party(a, "RETAILER", "Tenant A Retailer", null, null);
        UUID supplier = party(a, "SUPPLIER", "Synthetic Supplier", null, null);
        UUID doctorParty = party(a, "DOCTOR", "Dr Synthetic", null, null);
        invoice(a, books, books.branch(), customer, "INV/1", "2026-04-10", "POSTED", "1000", null);

        String[] paths = { "/history/summary", "/history/bills", "/history/returns", "/history/prescriptions?purpose=DISPENSING" };
        for (UUID id : new UUID[] { UUID.randomUUID(), retailer, supplier, doctorParty }) {
            for (String path : paths) {
                call(get(BASE + id + path), a).andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));
            }
        }
        // Cross-tenant: tenant B gets the same 404 on every endpoint and never sees tenant A's documents.
        for (String path : paths) {
            call(get(BASE + customer + path), b).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));
            mvc.perform(get(BASE + customer + path)).andExpect(status().isUnauthorized());
        }

        call(get(BASE + customer + "/history/bills?from=2026-05-02&to=2026-05-01"), a).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_HISTORY_RANGE_INVALID"));
        call(get(BASE + customer + "/history/returns?from=2026-05-02&to=2026-05-01"), a).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_HISTORY_RANGE_INVALID"));
        call(get(BASE + customer + "/history/bills?from=not-a-date"), a).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/history/bills?size=0"), a).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/history/bills?size=201"), a).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/history/returns?page=-1"), a).andExpect(status().isBadRequest());
        call(get(BASE + customer + "/history/prescriptions?purpose=DISPENSING&size=0"), a).andExpect(status().isBadRequest());
        call(get(BASE + "not-a-uuid/history/summary"), a).andExpect(status().isBadRequest());

        // OWNER, BRANCH_MANAGER, PHARMACIST and BILLING_OPERATOR hold what the page needs; the inventory manager does not.
        UUID branch = books.branch();
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            mvc.perform(get(BASE + customer + "/history/summary").header("Authorization", staffBearer(a, role, branch)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.figures.billCount").value(1))
                    .andExpect(jsonPath("$.access.outstandingVisible").value(false));
        }
        mvc.perform(get(BASE + customer + "/history/summary").header("Authorization", staffBearer(a, "INVENTORY_MANAGER", branch)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        // Returns need returns.sales.view, which the accountant lacks even though the accountant may open the summary.
        String accountant = staffBearer(a, "ACCOUNTANT", branch);
        mvc.perform(get(BASE + customer + "/history/summary").header("Authorization", accountant)).andExpect(status().isOk())
                .andExpect(jsonPath("$.access.returnsVisible").value(false));
        mvc.perform(get(BASE + customer + "/history/returns").header("Authorization", accountant))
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

    private UUID party(SignedUp who, String type, String name, String code, String phone) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, code, phone, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, code, phone, now, now));
        return id;
    }

    /** Credit days, credit limit and a party group called "Regulars". */
    private void creditTerms(SignedUp who, UUID party, int days, String limit) {
        UUID group = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into party_group (id, tenant_id, name, is_active, created_at, updated_at)
                    values (?, ?, 'Regulars', true, now(), now())""", group, who.tenantId());
            return jdbc.update("update party set credit_days = ?, credit_limit = ?::numeric, party_group_id = ? where id = ?",
                    days, limit, group, party);
        });
    }

    private UUID item(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, ?, ?, '3004', true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    /** A header-only invoice: the history reads the grand total. A null customer is a walk-in bill. */
    private UUID invoice(SignedUp who, Books books, UUID branch, UUID customer, String docNo, String date, String status,
            String grand, String paymentMode) {
        UUID id = Uuids.v7();
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    status, taxable_total, grand_total, payment_mode_label, posted_at, cancelled_at, cancel_reason,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, customer, status, grand, grand,
                paymentMode, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()),
                cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? "Synthetic test cancel" : null));
        return id;
    }

    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo, UUID item, String name) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate,
                    gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 1, 10, 5, 10, 10.5, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, invoice, lineNo, item, name));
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

    private UUID doctor(SignedUp who, String name) throws Exception {
        String res = mvc.perform(post("/api/v1/doctors").header("Authorization", who.bearer()).contentType(JSON)
                .content("{\"name\":\"" + name + "\"}")).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    /** A prescription through the real endpoint (sealed patient name), linked to a posted sale when one is given. */
    private UUID capture(SignedUp who, UUID branch, UUID invoice, UUID doctor, String rxNumber, String rxDate)
            throws Exception {
        String body = "{\"branchId\":\"" + branch + "\",\"schedule\":\"H\",\"rxNumber\":\"" + rxNumber + "\",\"rxDate\":\""
                + rxDate + "\",\"patientName\":\"Synthetic Patient\""
                + (invoice == null ? "" : ",\"invoiceId\":\"" + invoice + "\"")
                + (doctor == null ? "" : ",\"doctorId\":\"" + doctor + "\"") + "}";
        String res = mvc.perform(post("/api/v1/prescriptions").header("Authorization", who.bearer()).contentType(JSON)
                .content(body)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private long accessEvents(SignedUp who) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select count(*) from prescription_access_event where tenant_id = ?", Long.class, who.tenantId()));
        return n == null ? 0 : n;
    }

    private long accessEventsFor(SignedUp who, UUID rx, String purpose) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select count(*) from prescription_access_event where tenant_id = ? and prescription_id = ? and purpose = ?",
                Long.class, who.tenantId(), rx, purpose));
        return n == null ? 0 : n;
    }

    private long auditEntries(SignedUp who, UUID rx) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where tenant_id = ? and entity_id = ? and entity_type = 'PRESCRIPTION_ACCESS'",
                Long.class, who.tenantId(), rx.toString()));
        return n == null ? 0 : n;
    }

    /** Every audit row of the tenant flattened to text, to prove no patient or customer name was written. */
    private String auditText(SignedUp who) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> String.join("\n", jdbc.queryForList(
                "select coalesce(summary, '') || coalesce(before::text, '') || coalesce(after::text, '') "
                        + "from audit_log where tenant_id = ?", String.class, who.tenantId())));
    }

    /** A staff user of the role, working only at {@code branch} (none when null). */
    private String staffBearer(SignedUp owner, String role, UUID branch) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(),
                email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        if (branch != null) {
            TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                    "insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())",
                    user.getId(), owner.tenantId(), branch));
        }
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
