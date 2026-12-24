package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * Purchase returns, the history (/purchase/returns, RET-03) on PostgreSQL 17: list / filter / page / detail with its
 * batch-wise lines, the options, every validation, the database CHECKs, permissions and another tenant's data. There is
 * no create endpoint yet (posting a return is the Purchase return page), so returns are inserted with SQL under the
 * tenant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PurchaseReturnIntegrationTest {

    private static final String BASE = "/api/v1/purchase-returns";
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
    void listFilterPageAndDetailWithLines() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ret-main", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "Alpha Distributors");
        UUID beta = party(owner, "Beta Pharma");
        UUID amox = item(owner, "Amoxicillin 250");
        UUID cetri = item(owner, "Cetirizine 10");
        UUID batchA = batch(owner, books.branch(), amox, "AMX-01");
        UUID batchB = batch(owner, books.branch(), cetri, "CTZ-07");
        UUID invoice = invoice(owner, books, alpha, "SUP-INV-9");
        LocalDate today = LocalDate.now();

        UUID posted = insertReturn(owner, books, "PR/0001", today.minusDays(3), alpha, invoice, "EXPIRED", "POSTED", "Expired lot");
        line(owner, books, posted, 1, amox, batchA, "10", "12.5000", "125.0000", "12", "7.5000", "7.5000", "0", "140.0000");
        line(owner, books, posted, 2, cetri, batchB, "2.5", "4", "10.0000", "12", "0.6000", "0.6000", "0", "11.2000");
        UUID draft = insertReturn(owner, books, "PR/0002", today.minusDays(1), beta, null, "BREAKAGE", "DRAFT", null);
        UUID cancelled = insertReturn(owner, books, "PR/0003", today.minusDays(10), alpha, null, "WRONG_ITEM", "CANCELLED", null);

        // List: newest return date first, the summary shape.
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].id").value(draft.toString()))
                .andExpect(jsonPath("$.items[0].supplierName").value("Beta Pharma"))
                .andExpect(jsonPath("$.items[0].reasonLabel").value("Breakage"))
                .andExpect(jsonPath("$.items[0].lineCount").value(0))
                .andExpect(jsonPath("$.items[1].id").value(posted.toString()))
                .andExpect(jsonPath("$.items[1].docNo").value("PR/0001"))
                .andExpect(jsonPath("$.items[1].invoiceDocNo").value("PI/0001"))
                .andExpect(jsonPath("$.items[1].lineCount").value(2))
                .andExpect(jsonPath("$.items[1].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[2].id").value(cancelled.toString()));

        // Filters: supplier (the ?supplier= of the page), status, reason, branch, text, date range.
        call(get(BASE + "?supplierId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?supplierId=" + beta), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?status=POSTED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(posted.toString()));
        call(get(BASE + "?status=posted"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?reason=EXPIRED"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?branchId=" + books.branch()), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?branchId=" + UUID.randomUUID()), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=pr/0002"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=ALPHA"), owner).andExpect(jsonPath("$.totalItems").value(2));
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
        // A huge page number can't wrap the offset: it is refused (100000 at most).
        call(get(BASE + "?page=2147483647&size=200"), owner).andExpect(status().isBadRequest());

        // Detail: header, supplier, the invoice it goes against, the batch-wise lines (money 4 dp, qty 3 dp).
        call(get(BASE + "/" + posted), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.docNo").value("PR/0001"))
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.reason").value("EXPIRED"))
                .andExpect(jsonPath("$.reasonLabel").value("Expired"))
                .andExpect(jsonPath("$.notes").value("Expired lot"))
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.invoice.docNo").value("PI/0001"))
                .andExpect(jsonPath("$.invoice.supplierInvoiceNo").value("SUP-INV-9"))
                .andExpect(jsonPath("$.grandTotal").value("151.2000"))
                .andExpect(jsonPath("$.postedAt").exists())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1))
                .andExpect(jsonPath("$.lines[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.lines[0].batchNo").value("AMX-01"))
                .andExpect(jsonPath("$.lines[0].qty").value("10.000"))
                .andExpect(jsonPath("$.lines[0].rate").value("12.5000"))
                .andExpect(jsonPath("$.lines[0].lineTotal").value("140.0000"))
                .andExpect(jsonPath("$.lines[1].qty").value("2.500"));
        call(get(BASE + "/" + draft), owner).andExpect(jsonPath("$.invoice").doesNotExist())
                .andExpect(jsonPath("$.lines.length()").value(0)).andExpect(jsonPath("$.postedAt").doesNotExist());
        call(get(BASE + "/" + cancelled), owner).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Cancelled for the test"));
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_PURCHASE_RETURN_NOT_FOUND"));

        // Options: the five reasons in order, the three statuses.
        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.reasons.length()").value(5))
                .andExpect(jsonPath("$.reasons[0].code").value("EXPIRED"))
                .andExpect(jsonPath("$.reasons[4].label").value("Rate difference"))
                .andExpect(jsonPath("$.statuses.length()").value(3));
    }

    @Test
    void validationErrorsAreFriendlyProblems() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ret-valid", "items-terms");
        books(owner);
        call(get(BASE + "?status=DONE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_STATUS_INVALID"));
        call(get(BASE + "?reason=BORED"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_REASON_INVALID"));
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SEARCH_TOO_SHORT"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_DATE_RANGE_INVALID"));
        call(get(BASE + "?size=201"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?supplierId=not-a-uuid"), owner).andExpect(status().isBadRequest());
        // A blank search or status is "no filter", not an error.
        call(get(BASE + "?q=%20%20&status="), owner).andExpect(status().isOk());
    }

    @Test
    void databaseRulesHoldEvenWhenTheApplicationIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ret-db", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "Alpha Distributors");
        UUID amox = item(owner, "Amoxicillin 250");
        UUID batchA = batch(owner, books.branch(), amox, "AMX-01");
        UUID id = insertReturn(owner, books, "PR/0100", LocalDate.now(), supplier, null, "EXPIRED", "DRAFT", null);

        // An unknown reason, status or an empty number is refused.
        assertRejected(owner, insertSql("PR/0101", "BORED", "DRAFT", "null", "null", "null"), books, supplier);
        assertRejected(owner, insertSql("PR/0102", "EXPIRED", "DONE", "null", "null", "null"), books, supplier);
        assertRejected(owner, insertSql("   ", "EXPIRED", "DRAFT", "null", "null", "null"), books, supplier);
        // POSTED needs posted_at; CANCELLED needs both cancelled_at and a reason; DRAFT has none of them.
        assertRejected(owner, insertSql("PR/0103", "EXPIRED", "POSTED", "null", "null", "null"), books, supplier);
        assertRejected(owner, insertSql("PR/0104", "EXPIRED", "CANCELLED", "null", "now()", "null"), books, supplier);
        assertRejected(owner, insertSql("PR/0105", "EXPIRED", "DRAFT", "now()", "null", "null"), books, supplier);
        // The same number twice in a branch and year is refused.
        assertRejected(owner, insertSql("PR/0100", "EXPIRED", "DRAFT", "null", "null", "null"), books, supplier);
        // A line: quantity above zero, below 100000; one line per batch; a batch of another branch is refused.
        assertLineRejected(owner, books, id, 1, amox, batchA, "0");
        assertLineRejected(owner, books, id, 1, amox, batchA, "100000");
        line(owner, books, id, 1, amox, batchA, "1", "1.0000", "1.0000", "0", "0", "0", "0", "1.0000");
        assertLineRejected(owner, books, id, 2, amox, batchA, "1");
        assertLineRejected(owner, books, id, 2, amox, UUID.randomUUID(), "1");
    }

    @Test
    void anotherTenantNeverSeesAReturnAndTheListNeverLeaks() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ret-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ret-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        UUID supplierA = party(a, "Tenant A Supplier");
        UUID supplierB = party(b, "Tenant B Supplier");
        UUID returnA = insertReturn(a, booksA, "PR/0001", LocalDate.now(), supplierA, null, "EXPIRED", "DRAFT", null);
        UUID returnB = insertReturn(b, booksB, "PR/0001", LocalDate.now(), supplierB, null, "BREAKAGE", "DRAFT", null);

        // B can't read A's return: the same 404 as for an id that never existed.
        call(get(BASE + "/" + returnA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_PURCHASE_RETURN_NOT_FOUND"));
        // The list shows only the caller's own returns, for any filter, including A's supplier id, branch and number.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(returnB.toString()));
        call(get(BASE + "?supplierId=" + supplierA), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?branchId=" + booksA.branch()), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=Tenant A"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?reason=EXPIRED"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(returnA.toString()));
    }

    @Test
    void permissionsViewAndNoAccess() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ret-perm", "items-terms");
        Books books = books(a);
        UUID supplier = party(a, "Alpha Distributors");
        UUID id = insertReturn(a, books, "PR/0001", LocalDate.now(), supplier, null, "EXPIRED", "DRAFT", null);

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/options")).andExpect(status().isUnauthorized());
        // The write verbs are not routed at all yet: a POST is refused, never accepted.
        call(post(BASE).contentType(JSON).content("{}"), a).andExpect(status().is4xxClientError());

        // OWNER, BRANCH_MANAGER and INVENTORY_MANAGER (PAGES.md: OW BM IM) can see the history.
        call(get(BASE), a).andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isOk());
        }
        // Everyone else is refused, on every endpoint.
        for (String role : new String[] { "BILLING_OPERATOR", "ACCOUNTANT", "PHARMACIST" }) {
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

    private void assertRejected(SignedUp who, String sql, Books books, UUID supplier) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql,
                Uuids.v7(), who.tenantId(), books.branch(), books.fy(), supplier)))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    private void assertLineRejected(SignedUp who, Books books, UUID returnId, int lineNo, UUID item, UUID batch, String qty) {
        assertThatThrownBy(() -> line(who, books, returnId, lineNo, item, batch, qty, "1.0000", "1.0000", "0", "0", "0",
                "0", "1.0000")).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** A purchase_return insert with the status columns spelled out so a test can break one rule at a time. */
    private static String insertSql(String docNo, String reason, String status, String postedAt, String cancelledAt,
            String cancelReason) {
        return """
                insert into purchase_return (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, reason, status,
                                             posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, '%s', current_date, ?, '%s', '%s', %s, %s, %s, now(), now())"""
                .formatted(docNo, reason, status, postedAt, cancelledAt, cancelReason);
    }

    private UUID insertReturn(SignedUp who, Books books, String docNo, LocalDate date, UUID supplier, UUID invoice,
            String reason, String status, String notes) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        boolean posted = "POSTED".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_return (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, invoice_id,
                                             reason, notes, status, taxable_total, cgst_total, sgst_total, igst_total,
                                             grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?)""",
                id, who.tenantId(), books.branch(), books.fy(), docNo, java.sql.Date.valueOf(date), supplier, invoice,
                reason, notes, status, posted ? new java.math.BigDecimal("135.0000") : java.math.BigDecimal.ZERO,
                posted ? new java.math.BigDecimal("8.1000") : java.math.BigDecimal.ZERO,
                posted ? new java.math.BigDecimal("8.1000") : java.math.BigDecimal.ZERO,
                posted ? new java.math.BigDecimal("151.2000") : java.math.BigDecimal.ZERO,
                posted ? now : null, cancelled ? now : null, cancelled ? "Cancelled for the test" : null, now, now));
        return id;
    }

    private void line(SignedUp who, Books books, UUID returnId, int lineNo, UUID item, UUID batch, String qty, String rate,
            String taxable, String gstRate, String cgst, String sgst, String igst, String total) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_return_line (id, tenant_id, branch_id, return_id, line_no, item_id, batch_id, qty,
                                                  rate, taxable, gst_rate, cgst, sgst, igst, line_total, created_at,
                                                  updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?::numeric, ?::numeric, ?::numeric,
                        ?::numeric, ?::numeric, ?, ?)""",
                Uuids.v7(), who.tenantId(), books.branch(), returnId, lineNo, item, batch, qty, rate, taxable, gstRate,
                cgst, sgst, igst, total, now, now));
    }

    private UUID batch(SignedUp who, UUID branch, UUID item, String batchNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, created_at, updated_at)
                values (?, ?, ?, ?, ?, current_date + 400, 50, now(), now())""", id, who.tenantId(), branch, item, batchNo));
        return id;
    }

    private UUID invoice(SignedUp who, Books books, UUID supplier, String supplierInvoiceNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                                              supplier_invoice_no, supplier_invoice_date, created_at, updated_at)
                values (?, ?, ?, ?, 'PI/0001', current_date, ?, ?, current_date, now(), now())""",
                id, who.tenantId(), books.branch(), books.fy(), supplier, supplierInvoiceNo));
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

    private UUID party(SignedUp who, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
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
