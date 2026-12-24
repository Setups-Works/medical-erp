package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Sales returns, the history (/sales/returns, RET-01) on PostgreSQL 17: list / filter / page / summary / detail with
 * its lines, the options, every validation, the database CHECKs, permissions and another tenant's data. There is no
 * create endpoint (no posted sales invoice exists yet), so returns are inserted with SQL under the tenant. Synthetic
 * data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesReturnIntegrationTest {

    private static final String BASE = "/api/v1/sales-returns";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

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
    void anEmptyTenantSeesAnEmptyListWithNewReturnOpenAndExchangeNotBuilt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sret-empty", "items-terms");
        books(owner);
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0)).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.summary.returnCount").value(0))
                .andExpect(jsonPath("$.summary.netTotal").value("0.0000"))
                .andExpect(jsonPath("$.summary.draftCount").value(0))
                .andExpect(jsonPath("$.actions[0].key").value("NEW_RETURN"))
                .andExpect(jsonPath("$.actions[0].available").value(true))
                .andExpect(jsonPath("$.actions[1].key").value("EXCHANGE"))
                .andExpect(jsonPath("$.actions[1].available").value(false));
    }

    @Test
    void listFilterPageSummaryAndDetailWithLines() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sret-main", "items-terms");
        Books books = books(owner);
        UUID asha = party(owner, "Asha Customer", "CUSTOMER");
        UUID amox = item(owner, "Amoxicillin 250");
        UUID batchA = batch(owner, books.branch(), amox, "AMX-01");
        UUID invoice = invoice(owner, books, asha, "INV/0001");
        UUID invoiceLine = salesLine(owner, books, invoice, amox, batchA);
        LocalDate today = LocalDate.now();

        UUID posted = insertReturn(owner, books, "SR/0001", today.minusDays(3), invoice, asha, null, "WRONG_ITEM",
                "POSTED", "Wrong strength");
        returnLine(owner, books, posted, 1, invoiceLine, amox, batchA, "2", "10.0000", "SALEABLE");
        returnLine(owner, books, posted, 2, null, amox, null, "1.5", "10.0000", "NOT_SALEABLE");
        UUID draft = insertReturn(owner, books, "SR/0002", today.minusDays(1), null, null, "Ravi Walk-in",
                "DAMAGED", "DRAFT", null);
        UUID cancelled = insertReturn(owner, books, "SR/0003", today.minusDays(10), null, asha, null,
                "CUSTOMER_CHANGED_MIND", "CANCELLED", null);

        // List: newest return date first, the summary shape; a walk-in shows the typed name, a named customer the party.
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].id").value(draft.toString()))
                .andExpect(jsonPath("$.items[0].customerName").value("Ravi Walk-in"))
                .andExpect(jsonPath("$.items[0].partyId").doesNotExist())
                .andExpect(jsonPath("$.items[0].salesInvoiceNo").doesNotExist())
                .andExpect(jsonPath("$.items[0].reasonLabel").value("Damaged"))
                .andExpect(jsonPath("$.items[0].lineCount").value(0))
                .andExpect(jsonPath("$.items[1].id").value(posted.toString()))
                .andExpect(jsonPath("$.items[1].returnNo").value("SR/0001"))
                .andExpect(jsonPath("$.items[1].customerName").value("Asha Customer"))
                .andExpect(jsonPath("$.items[1].salesInvoiceNo").value("INV/0001"))
                .andExpect(jsonPath("$.items[1].salesInvoiceId").value(invoice.toString()))
                .andExpect(jsonPath("$.items[1].lineCount").value(2))
                .andExpect(jsonPath("$.items[1].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[1].net").value("112.5000"))
                .andExpect(jsonPath("$.items[1].postedAt").exists())
                .andExpect(jsonPath("$.items[2].id").value(cancelled.toString()))
                // Summary: whole set; net counts POSTED only; one draft.
                .andExpect(jsonPath("$.summary.returnCount").value(3))
                .andExpect(jsonPath("$.summary.netTotal").value("112.5000"))
                .andExpect(jsonPath("$.summary.draftCount").value(1));

        // Filters: status, reason, branch, customer, text (return no, customer name, invoice no), date range.
        call(get(BASE + "?status=POSTED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(posted.toString()))
                .andExpect(jsonPath("$.summary.draftCount").value(0));
        call(get(BASE + "?status=posted"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?status=DRAFT"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.summary.netTotal").value("0.0000"))
                .andExpect(jsonPath("$.summary.draftCount").value(1));
        call(get(BASE + "?reason=WRONG_ITEM"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?branchId=" + books.branch()), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?partyId=" + asha), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=sr/0002"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=ASHA"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=walk-in"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=inv/0001"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(posted.toString()));
        // % and _ are plain letters in a search, not wildcards.
        call(get(BASE + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?from=" + today.minusDays(4) + "&to=" + today.minusDays(2)), owner)
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(posted.toString()));

        // Paging.
        call(get(BASE + "?size=2&page=0"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(BASE + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(cancelled.toString()));
        call(get(BASE + "?size=2&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?page=2147483647&size=100"), owner).andExpect(status().isBadRequest());

        // Detail: header, invoice link, lines (money and quantities 4 dp), restock marks.
        call(get(BASE + "/" + posted), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.returnNo").value("SR/0001"))
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.reasonCode").value("WRONG_ITEM"))
                .andExpect(jsonPath("$.reasonLabel").value("Wrong item given"))
                .andExpect(jsonPath("$.notes").value("Wrong strength"))
                .andExpect(jsonPath("$.customerName").value("Asha Customer"))
                .andExpect(jsonPath("$.invoice.id").value(invoice.toString()))
                .andExpect(jsonPath("$.invoice.docNo").value("INV/0001"))
                .andExpect(jsonPath("$.net").value("112.5000"))
                .andExpect(jsonPath("$.postedAt").exists())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1))
                .andExpect(jsonPath("$.lines[0].salesLineId").value(invoiceLine.toString()))
                .andExpect(jsonPath("$.lines[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.lines[0].batchNo").value("AMX-01"))
                .andExpect(jsonPath("$.lines[0].qty").value("2.0000"))
                .andExpect(jsonPath("$.lines[0].rate").value("10.0000"))
                .andExpect(jsonPath("$.lines[0].restockState").value("SALEABLE"))
                .andExpect(jsonPath("$.lines[1].qty").value("1.5000"))
                .andExpect(jsonPath("$.lines[1].batchId").doesNotExist())
                .andExpect(jsonPath("$.lines[1].restockState").value("NOT_SALEABLE"));
        call(get(BASE + "/" + draft), owner).andExpect(jsonPath("$.invoice").doesNotExist())
                .andExpect(jsonPath("$.lines.length()").value(0)).andExpect(jsonPath("$.postedAt").doesNotExist());
        call(get(BASE + "/" + cancelled), owner).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Cancelled for the test"));
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_RETURN_NOT_FOUND"));

        // Options: the four reasons in order, the three statuses.
        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.reasons.length()").value(4))
                .andExpect(jsonPath("$.reasons[0].code").value("CUSTOMER_CHANGED_MIND"))
                .andExpect(jsonPath("$.reasons[3].label").value("Expired"))
                .andExpect(jsonPath("$.statuses.length()").value(3));
    }

    @Test
    void validationErrorsAreFriendlyProblems() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sret-valid", "items-terms");
        books(owner);
        call(get(BASE + "?status=DONE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_STATUS_INVALID"));
        call(get(BASE + "?reason=BORED"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_REASON_INVALID"));
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_SEARCH_TOO_SHORT"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_DATE_RANGE_INVALID"));
        call(get(BASE + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?partyId=not-a-uuid"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?from=2026-13-40"), owner).andExpect(status().isBadRequest());
        // An unknown branch or customer is a 404, not an empty list.
        call(get(BASE + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_BRANCH_NOT_FOUND"));
        call(get(BASE + "?partyId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_CUSTOMER_NOT_FOUND"));
        // A blank search, status or reason is "no filter", not an error.
        call(get(BASE + "?q=%20%20&status=&reason="), owner).andExpect(status().isOk());
    }

    @Test
    void databaseRulesHoldEvenWhenTheApplicationIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sret-db", "items-terms");
        Books books = books(owner);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-01");
        UUID id = insertReturn(owner, books, "SR/0100", LocalDate.now(), null, null, null, "WRONG_ITEM", "DRAFT", null);

        // An unknown reason or status, an empty number, a blank name or note is refused.
        assertRejected(owner, insertSql("SR/0101", "BORED", "DRAFT", "null", "null", "null"), books);
        assertRejected(owner, insertSql("SR/0102", "WRONG_ITEM", "DONE", "null", "null", "null"), books);
        assertRejected(owner, insertSql("   ", "WRONG_ITEM", "DRAFT", "null", "null", "null"), books);
        // POSTED needs posted_at; CANCELLED needs both cancelled_at and a reason; DRAFT has none of them.
        assertRejected(owner, insertSql("SR/0103", "WRONG_ITEM", "POSTED", "null", "null", "null"), books);
        assertRejected(owner, insertSql("SR/0104", "WRONG_ITEM", "CANCELLED", "null", "now()", "null"), books);
        assertRejected(owner, insertSql("SR/0105", "WRONG_ITEM", "DRAFT", "now()", "null", "null"), books);
        // The same number twice in a branch and year is refused.
        assertRejected(owner, insertSql("SR/0100", "WRONG_ITEM", "DRAFT", "null", "null", "null"), books);
        // An invoice of another branch / tenant, or a customer that is not the tenant's, is refused.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, sales_invoice_id,
                                          reason_code, created_at, updated_at)
                values (?, ?, ?, ?, 'SR/0106', current_date, ?, 'WRONG_ITEM', now(), now())""",
                Uuids.v7(), owner.tenantId(), books.branch(), books.fy(), UUID.randomUUID())))
                .isInstanceOf(DataIntegrityViolationException.class);
        // A line: quantity above zero and below 100000, a known restock mark, one number per return, own batch.
        assertLineRejected(owner, books, id, 1, item, batch, "0", "PENDING");
        assertLineRejected(owner, books, id, 1, item, batch, "100000", "PENDING");
        assertLineRejected(owner, books, id, 1, item, batch, "1", "MAYBE");
        returnLine(owner, books, id, 1, null, item, batch, "1", "1.0000", "PENDING");
        assertLineRejected(owner, books, id, 1, item, batch, "1", "PENDING");
        assertLineRejected(owner, books, id, 2, item, UUID.randomUUID(), "1", "PENDING");
    }

    @Test
    void anotherTenantNeverSeesAReturnAndTheListNeverLeaks() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sret-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "sret-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        UUID customerA = party(a, "Tenant A Customer", "CUSTOMER");
        UUID returnA = insertReturn(a, booksA, "SR/0001", LocalDate.now(), null, customerA, null, "DAMAGED", "DRAFT",
                null);
        UUID returnB = insertReturn(b, booksB, "SR/0001", LocalDate.now(), null, null, "B Walk-in", "EXPIRED", "DRAFT",
                null);

        // B can't read A's return: the same 404 as for an id that never existed.
        call(get(BASE + "/" + returnA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_RETURN_NOT_FOUND"));
        // The list shows only the caller's own returns; A's branch and customer ids are unknown to B (404).
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(returnB.toString()))
                .andExpect(jsonPath("$.summary.returnCount").value(1));
        call(get(BASE + "?partyId=" + customerA), b).andExpect(status().isNotFound());
        call(get(BASE + "?branchId=" + booksA.branch()), b).andExpect(status().isNotFound());
        call(get(BASE + "?q=Tenant A"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?reason=DAMAGED"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(returnA.toString()));
    }

    @Test
    void permissionsViewAndNoAccess() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sret-perm", "items-terms");
        Books books = books(a);
        UUID id = insertReturn(a, books, "SR/0001", LocalDate.now(), null, null, null, "DAMAGED", "DRAFT", null);

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/options")).andExpect(status().isUnauthorized());
        // The write verbs are not routed at all: a POST is refused, never accepted.
        call(post(BASE).contentType(JSON).content("{}"), a).andExpect(status().is4xxClientError());

        // OWNER, BRANCH_MANAGER, PHARMACIST and BILLING_OPERATOR (PAGES.md: OW BM PH BO) can see the history.
        call(get(BASE), a).andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isOk());
        }
        // Everyone else is refused, on every endpoint.
        for (String role : new String[] { "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void assertRejected(SignedUp who, String sql, Books books) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql,
                Uuids.v7(), who.tenantId(), books.branch(), books.fy())))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    private void assertLineRejected(SignedUp who, Books books, UUID returnId, int lineNo, UUID item, UUID batch,
            String qty, String restock) {
        assertThatThrownBy(() -> returnLine(who, books, returnId, lineNo, null, item, batch, qty, "1.0000", restock))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** A sales_return insert with the status columns spelled out so a test can break one rule at a time. */
    private static String insertSql(String returnNo, String reason, String status, String postedAt, String cancelledAt,
            String cancelReason) {
        return """
                insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, reason_code, status,
                                          posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, '%s', current_date, '%s', '%s', %s, %s, %s, now(), now())"""
                .formatted(returnNo, reason, status, postedAt, cancelledAt, cancelReason);
    }

    private UUID insertReturn(SignedUp who, Books books, String returnNo, LocalDate date, UUID invoice, UUID party,
            String customerName, String reason, String status, String notes) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        boolean posted = "POSTED".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, sales_invoice_id,
                                          party_id, customer_name, reason_code, notes, status, taxable_total,
                                          cgst_total, sgst_total, round_off, grand_total, posted_at, cancelled_at,
                                          cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, who.tenantId(), books.branch(), books.fy(), returnNo, java.sql.Date.valueOf(date), invoice, party,
                customerName, reason, notes, status, posted ? new BigDecimal("100.0000") : BigDecimal.ZERO,
                posted ? new BigDecimal("6.0000") : BigDecimal.ZERO,
                posted ? new BigDecimal("6.0000") : BigDecimal.ZERO,
                posted ? new BigDecimal("0.5000") : BigDecimal.ZERO,
                posted ? new BigDecimal("112.5000") : BigDecimal.ZERO,
                posted ? now : null, cancelled ? now : null, cancelled ? "Cancelled for the test" : null, now, now));
        return id;
    }

    private void returnLine(SignedUp who, Books books, UUID returnId, int lineNo, UUID salesLine, UUID item,
            UUID batch, String qty, String rate, String restock) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_return_line (id, tenant_id, branch_id, return_id, line_no, sales_line_id, item_id,
                                               item_name, batch_id, batch_no, qty, rate, gst_rate, taxable, line_total,
                                               restock_state, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 'Amoxicillin 250', ?, ?, ?::numeric, ?::numeric, 12, 10, 11.2, ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), books.branch(), returnId, lineNo, salesLine, item, batch,
                batch == null ? null : "AMX-01", qty, rate, restock, now, now));
    }

    private UUID batch(SignedUp who, UUID branch, UUID item, String batchNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, created_at, updated_at)
                values (?, ?, ?, ?, ?, current_date + 400, 50, now(), now())""", id, who.tenantId(), branch, item, batchNo));
        return id;
    }

    private UUID invoice(SignedUp who, Books books, UUID party, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                                           status, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, current_date, ?, 'POSTED', 200, now(), now(), now())""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo, party));
        return id;
    }

    private UUID salesLine(SignedUp who, Books books, UUID invoice, UUID item, UUID batch) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, batch_id,
                                        batch_no, qty, rate, gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, 1, ?, 'Amoxicillin 250', ?, 'AMX-01', 5, 10, 12, 50, 56, now(), now())""",
                id, who.tenantId(), books.branch(), invoice, item, batch));
        return id;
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
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID party(SignedUp who, String name, String type) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, true, now(), now())""",
                id, who.tenantId(), name));
        return id;
    }

    private String staff(SignedUp owner, String role, UUID... branches) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(
                owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role),
                Instant.now())));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            for (UUID b : List.of(branches)) {
                jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())",
                        user.getId(), owner.tenantId(), b);
            }
            return null;
        });
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
