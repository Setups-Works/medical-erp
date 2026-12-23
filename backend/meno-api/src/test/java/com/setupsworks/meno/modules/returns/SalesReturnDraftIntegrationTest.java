package com.setupsworks.meno.modules.returns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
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
 * Draft sales returns (/sales/returns/new, RET-01, POS-12) on PostgreSQL 17: find a posted invoice, save a draft from
 * its lines, every refusal, no stock movement, idempotency, cancel, permissions and another tenant's data. Synthetic
 * data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.returns.sales.max-lines=2",
        "meno.returns.sales.invoice-search-limit=1"
})
@AutoConfigureMockMvc
class SalesReturnDraftIntegrationTest {

    private static final String BASE = "/api/v1/sales-returns";
    private static final String PICK = BASE + "/returnable-invoices";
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

    /** PLT-19: a draft return above the owner's value makes an approval request the approver sees. */
    @Test
    void aReturnAboveTheApprovalValueMakesARequestForAnApprover() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "srd-appr", "items-terms");
        Books books = books(owner);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-02", "10");
        Sold sold = invoice(owner, books, "INV/26-27/00001", "Asha Customer", "POSTED", item, batch);
        series(owner, books);
        String ok = body(sold.invoice(), "DAMAGED", "Box crushed", line(sold.line1(), "2", "SALEABLE"));
        // The rule is off: a draft makes no request.
        call(post(BASE).contentType(JSON).content(ok), owner).andExpect(status().isCreated());
        call(get("/api/v1/approvals?type=RETURN"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/approvals/rules/RETURN").header("If-Match", "\"0\"")
                .contentType(JSON).content("{\"enabled\":true,\"threshold\":\"1\",\"allowSelfApproval\":false}"), owner).andExpect(status().isOk());
        String second = body(sold.invoice(), "DAMAGED", "Box crushed", line(sold.line2(), "1", "SALEABLE"));
        call(post(BASE).contentType(JSON).content(second), owner).andExpect(status().isCreated());
        call(get("/api/v1/approvals?type=RETURN"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].status").value("PENDING"))
                .andExpect(jsonPath("$.items[0].summary").value(org.hamcrest.Matchers.containsString("Sales return")));
    }

    @Test
    void postingTakesSaleableStockBackRaisesTheCreditNoteAndBooksIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "srd-post", "items-terms");
        Books books = books(owner);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-03", "10");
        Sold sold = invoice(owner, books, "INV/26-27/00001", "Asha Customer", "POSTED", item, batch);
        series(owner, books);
        noteSeries(owner, books);
        String id = draft(owner, body(sold.invoice(), "DAMAGED", null, line(sold.line1(), "2", "SALEABLE"),
                line(sold.line2(), "1.5", "PENDING")));

        // A walk-in bill has no account, and a line nobody has looked at can't be posted.
        postReturn(owner, id, "ADJUST_OUTSTANDING", "0", UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_SETTLE_NEEDS_CUSTOMER"));
        postReturn(owner, id, "REFUND", "0", UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_CONDITION_PENDING"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update sales_return_line set restock_state = 'NOT_SALEABLE' where return_id = ? and line_no = 2",
                UUID.fromString(id)));

        UUID key = UUID.randomUUID();
        // line 1 is 22.4 and line 2 11.8125: 34.2125, rounded to 34.21.
        postReturn(owner, id, "REFUND", "0", key).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.creditNoteNo").value(org.hamcrest.Matchers.startsWith("CN")))
                .andExpect(jsonPath("$.net").value("34.2100"))
                .andExpect(jsonPath("$.roundOff").value("-0.0026"));
        assertThat(number(owner, "select qty from stock_balance where batch_id = ?", batch)).isEqualByComparingTo("12");
        assertThat(number(owner, "select sum(qty_change) from inventory_movement where source_id = ? and movement_type = 'SALES_RETURN'",
                UUID.fromString(id))).isEqualByComparingTo("2");
        assertThat(number(owner, "select grand_total from sales_credit_note where sales_return_id = ?", UUID.fromString(id)))
                .isEqualByComparingTo("34.21");
        assertThat(number(owner, "select count(*) from voucher v join sales_credit_note n on n.id = v.source_id where n.sales_return_id = ?",
                UUID.fromString(id))).isEqualByComparingTo("1");

        // The same key is answered; anything else finds it already posted.
        postReturn(owner, id, "REFUND", "0", key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("POSTED"));
        postReturn(owner, id, "REFUND", "1", UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_NOT_POSTABLE"));
        assertThat(number(owner, "select qty from stock_balance where batch_id = ?", batch)).isEqualByComparingTo("12");

        SignedUp other = CrossTenantSupport.signUp(mvc, "srd-post-other", "items-terms");
        postReturn(other, id, "REFUND", "1", UUID.randomUUID()).andExpect(status().isNotFound());
    }

    @Test
    void aCreditNoteAfterTheSection34DateCarriesNoTax() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "srd-late", "items-terms");
        Books books = books(owner);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-04", "10");
        Sold sold = invoice(owner, books, "INV/22-23/00001", "Asha Customer", "POSTED", item, batch);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update sales_invoice set doc_date = current_date - 1100 where id = ?", sold.invoice()));
        series(owner, books);
        noteSeries(owner, books);
        String id = draft(owner, body(sold.invoice(), "DAMAGED", null, line(sold.line1(), "2", "SALEABLE")));
        postReturn(owner, id, "REFUND", "0", UUID.randomUUID()).andExpect(status().isOk());
        assertThat(number(owner, "select cgst_total + sgst_total + igst_total from sales_credit_note where sales_return_id = ?",
                UUID.fromString(id))).isEqualByComparingTo("0");
        assertThat(number(owner, "select taxable_total from sales_credit_note where sales_return_id = ?", UUID.fromString(id)))
                .isEqualByComparingTo("22.4");
        assertThat(number(owner, "select count(*) from sales_credit_note where sales_return_id = ? and not gst_adjusted",
                UUID.fromString(id))).isEqualByComparingTo("1");
    }

    private String draft(SignedUp who, String body) throws Exception {
        return JsonPath.read(call(post(BASE).contentType(JSON).content(body), who).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions postReturn(SignedUp who, String id, String settle, String version, UUID key) throws Exception {
        return call(post(BASE + "/" + id + "/post").contentType(JSON).header("If-Match", "\"" + version + "\"")
                .header("Idempotency-Key", key.toString()).content("{\"settleMode\":\"" + settle + "\"}"), who);
    }

    private java.math.BigDecimal number(SignedUp who, String sql, UUID id) {
        return TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForObject(sql, java.math.BigDecimal.class, id));
    }

    private void noteSeries(SignedUp owner, Books books) throws Exception {
        call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"CN\",\"fyId\":\"%s\",\"prefix\":\"CN\",\"padding\":5}"
                        .formatted(books.branch(), books.fy())), owner).andExpect(status().isCreated());
    }

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    private record Sold(UUID invoice, UUID line1, UUID line2, UUID batch) {
    }

    @Test
    void picksAPostedInvoiceSavesADraftWithoutTouchingStockThenCancelsIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "srd-main", "items-terms");
        Books books = books(owner);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-01", "10");
        Sold sold = invoice(owner, books, "INV/26-27/00001", "Asha Customer", "POSTED", item, batch);
        // A draft and a cancelled invoice are never offered.
        invoice(owner, books, "INV/26-27/00002", "Asha Draft", "DRAFT", item, batch);
        invoice(owner, books, "INV/26-27/00003", "Asha Cancelled", "CANCELLED", item, batch);

        call(get(BASE + "/options"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.maxLines").value(2))
                .andExpect(jsonPath("$.invoiceSearchLimit").value(1))
                .andExpect(jsonPath("$.restockStates[*]").value(org.hamcrest.Matchers.contains("SALEABLE",
                        "NOT_SALEABLE", "PENDING")))
                .andExpect(jsonPath("$.reasons[0].code").value("CUSTOMER_CHANGED_MIND"));
        call(get(BASE), owner).andExpect(jsonPath("$.actions[0].key").value("NEW_RETURN"))
                .andExpect(jsonPath("$.actions[0].available").value(true))
                .andExpect(jsonPath("$.actions[1].available").value(false));

        // Search: 2+ letters on the number or the customer name, only POSTED, at most the configured limit.
        call(get(PICK + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_SEARCH_TOO_SHORT"));
        call(get(PICK + "?q=asha"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(sold.invoice().toString()))
                .andExpect(jsonPath("$.items[0].docNo").value("INV/26-27/00001"))
                .andExpect(jsonPath("$.items[0].customerName").value("Asha Customer"))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.limit").value(1));
        call(get(PICK + "?q=00001"), owner).andExpect(jsonPath("$.items.length()").value(1));
        call(get(PICK + "?q=Draft"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(PICK + "?q=asha&branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_BRANCH_NOT_FOUND"));

        call(get(PICK + "/" + sold.invoice()), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoice.docNo").value("INV/26-27/00001"))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].salesLineId").value(sold.line1().toString()))
                .andExpect(jsonPath("$.lines[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.lines[0].batchNo").value("AMX-01"))
                .andExpect(jsonPath("$.lines[0].soldQty").value("5.0000"))
                .andExpect(jsonPath("$.lines[0].returnedQty").value("0.0000"))
                .andExpect(jsonPath("$.lines[0].returnableQty").value("5.0000"))
                .andExpect(jsonPath("$.lines[0].rate").value("10.0000"))
                .andExpect(jsonPath("$.lines[0].gstRate").value("12.0000"));

        String ok = body(sold.invoice(), "DAMAGED", "Box crushed", line(sold.line1(), "2", "SALEABLE"),
                line(sold.line2(), "1.5", null));
        // No series yet: a friendly 409 and nothing saved.
        call(post(BASE).contentType(JSON).content(ok), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"));
        series(owner, books);

        String key = UUID.randomUUID().toString();
        String res = call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(ok), owner)
                .andExpect(status().isCreated()).andExpect(header().exists("Location"))
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.returnNo").value(org.hamcrest.Matchers.startsWith("SR")))
                .andExpect(jsonPath("$.invoice.docNo").value("INV/26-27/00001"))
                .andExpect(jsonPath("$.customerName").value("Asha Customer"))
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.reasonCode").value("DAMAGED"))
                .andExpect(jsonPath("$.notes").value("Box crushed"))
                // line 1: 2 of 5 at 10.0000, 12%: taxable 20, cgst 3 x 2/5 = 1.2, total 56 x 2/5 = 22.4
                .andExpect(jsonPath("$.lines[0].qty").value("2.0000"))
                .andExpect(jsonPath("$.lines[0].taxable").value("20.0000"))
                .andExpect(jsonPath("$.lines[0].cgst").value("1.2000"))
                .andExpect(jsonPath("$.lines[0].sgst").value("1.2000"))
                .andExpect(jsonPath("$.lines[0].igst").value("0.0000"))
                .andExpect(jsonPath("$.lines[0].lineTotal").value("22.4000"))
                .andExpect(jsonPath("$.lines[0].restockState").value("SALEABLE"))
                // line 2: 1.5 of 3 at 7.5, 5%: taxable 11.25, cgst 0.5625 x 1.5/3 = 0.28125 -> 0.2813 (half up),
                // total 23.625 x 1.5/3 = 11.8125
                .andExpect(jsonPath("$.lines[1].taxable").value("11.2500"))
                .andExpect(jsonPath("$.lines[1].cgst").value("0.2813"))
                .andExpect(jsonPath("$.lines[1].lineTotal").value("11.8125"))
                .andExpect(jsonPath("$.lines[1].restockState").value("PENDING"))
                .andExpect(jsonPath("$.taxableTotal").value("31.2500"))
                .andExpect(jsonPath("$.cgstTotal").value("1.4813"))
                .andExpect(jsonPath("$.net").value("34.2125"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");

        // Replay: the same key returns the same return (200); another invoice under the same key is a mismatch.
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(ok), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key)
                .content(body(UUID.randomUUID(), "DAMAGED", null, line(sold.line1(), "1", null))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.summary.draftCount").value(1));

        // The draft holds what it returns: 3 of 5 and 1.5 of 3 are left; asking for 3.0001 is refused.
        call(get(PICK + "/" + sold.invoice()), owner).andExpect(jsonPath("$.lines[0].returnedQty").value("2.0000"))
                .andExpect(jsonPath("$.lines[0].returnableQty").value("3.0000"))
                .andExpect(jsonPath("$.lines[1].returnableQty").value("1.5000"));
        refused(owner, body(sold.invoice(), "DAMAGED", null, line(sold.line1(), "3.0001", null)), 422,
                "RETURNS_QTY_EXCEEDS_SOLD");
        call(post(BASE).contentType(JSON).content(body(sold.invoice(), "DAMAGED", null, line(sold.line1(), "3", null))),
                owner).andExpect(status().isCreated());

        // A draft is a record only: the batch keeps its stock and the ledger has no row.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThat(jdbc.queryForObject("select qty from stock_balance where batch_id = ?", String.class, batch))
                    .isEqualTo("10.0000");
            assertThat(jdbc.queryForObject("select count(*) from inventory_movement where batch_id = ?",
                    Integer.class, batch)).isZero();
            return null;
        });

        String cancel = "{\"reason\":\"Entered twice\"}";
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).content(cancel).header("If-Match", "\"9\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).content("{\"reason\":\"  \"}")
                .header("If-Match", "\"0\""), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_CANCEL_REASON_INVALID"));
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).content(cancel).header("If-Match", "\"0\""), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Entered twice"));
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).content(cancel).header("If-Match", "\"1\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_SALES_NOT_CANCELLABLE"));
        // A cancelled draft gives its quantity back: only the second draft (3 of 5) still counts.
        call(get(PICK + "/" + sold.invoice()), owner).andExpect(jsonPath("$.lines[0].returnedQty").value("3.0000"))
                .andExpect(jsonPath("$.lines[1].returnableQty").value("3.0000"));
        // Each write left an audit row.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThat(jdbc.queryForObject("select count(*) from audit_log where entity_type = 'SALES_RETURN'",
                    Integer.class)).isGreaterThanOrEqualTo(3);
            return null;
        });
    }

    @Test
    void refusesWhatBreaksTheRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "srd-rules", "items-terms");
        Books books = books(owner);
        series(owner, books);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-01", "10");
        Sold sold = invoice(owner, books, "INV/1", "Asha", "POSTED", item, batch);
        Sold draft = invoice(owner, books, "INV/2", "Asha", "DRAFT", item, batch);
        Sold third = invoice(owner, books, "INV/3", "Ravi", "POSTED", item, batch);
        UUID inv = sold.invoice();

        refused(owner, "{\"reasonCode\":\"DAMAGED\",\"lines\":[" + line(sold.line1(), "1", null) + "]}", 400, null);
        refused(owner, body(inv, "DAMAGED", null), 400, null);
        refused(owner, body(inv, "NOPE", null, line(sold.line1(), "1", null)), 400, "RETURNS_SALES_REASON_INVALID");
        refused(owner, body(inv, "DAMAGED", null, line(sold.line1(), "0", null)), 400, null);
        refused(owner, body(inv, "DAMAGED", null, line(sold.line1(), "1.23456", null)), 400, null);
        refused(owner, body(inv, "DAMAGED", null, line(sold.line1(), "1", "MAYBE")), 400,
                "RETURNS_SALES_RESTOCK_STATE_INVALID");
        refused(owner, body(inv, "DAMAGED", "x".repeat(501), line(sold.line1(), "1", null)), 400, null);
        refused(owner, body(inv, "DAMAGED", null, line(sold.line1(), "5.0001", null)), 422, "RETURNS_QTY_EXCEEDS_SOLD");
        refused(owner, body(inv, "DAMAGED", null, line(sold.line1(), "1", null), line(sold.line1(), "1", null)), 422,
                "RETURNS_SALES_DUPLICATE_LINE");
        refused(owner, body(inv, "DAMAGED", null, line(sold.line1(), "1", null), line(sold.line2(), "1", null),
                line(UUID.randomUUID(), "1", null)), 400, "RETURNS_SALES_TOO_MANY_LINES");
        // a line of another invoice, and an invoice that is a draft or does not exist
        refused(owner, body(inv, "DAMAGED", null, line(third.line1(), "1", null)), 404,
                "RETURNS_SALES_LINE_NOT_ON_INVOICE");
        refused(owner, body(draft.invoice(), "DAMAGED", null, line(draft.line1(), "1", null)), 404,
                "RETURNS_SALES_INVOICE_NOT_FOUND");
        refused(owner, body(UUID.randomUUID(), "DAMAGED", null, line(sold.line1(), "1", null)), 404,
                "RETURNS_SALES_INVOICE_NOT_FOUND");
        call(get(PICK + "/" + draft.invoice()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_INVOICE_NOT_FOUND"));
        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(0));

        // Database invariant: the same sales line cannot be on one return twice, even by SQL.
        String saved = call(post(BASE).contentType(JSON).content(body(inv, "DAMAGED", null,
                line(sold.line1(), "1", null))), owner).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        UUID returnId = UUID.fromString(JsonPath.read(saved, "$.id"));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                        insert into sales_return_line (id, tenant_id, branch_id, return_id, line_no, sales_line_id,
                               item_id, item_name, qty, rate, gst_rate, taxable, line_total, created_at, updated_at)
                        values (?, ?, ?, ?, 2, ?, ?, 'Amoxicillin 250', 1, 1, 12, 1, 1, now(), now())""",
                        Uuids.v7(), owner.tenantId(), books.branch(), returnId, sold.line1(), item)));
    }

    @Test
    void anotherTenantsInvoiceLineAndReturnAreNotFound() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "srd-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "srd-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        series(a, booksA);
        series(b, booksB);
        Sold soldA = invoice(a, booksA, "INV/A/1", "Tenant A Customer", "POSTED", item(a, "Item A"), null);
        Sold soldB = invoice(b, booksB, "INV/B/1", "Tenant B Customer", "POSTED", item(b, "Item B"), null);

        String res = call(post(BASE).contentType(JSON).content(body(soldA.invoice(), "DAMAGED", null,
                line(soldA.line1(), "1", null))), a).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        String id = JsonPath.read(res, "$.id");

        // B can't see, search, return against or cancel anything of A's.
        call(get(PICK + "/" + soldA.invoice()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_INVOICE_NOT_FOUND"));
        call(get(PICK + "?q=Tenant A"), b).andExpect(jsonPath("$.items.length()").value(0));
        call(get(PICK + "?q=Tenant B"), b).andExpect(jsonPath("$.items.length()").value(1));
        call(get(PICK + "?q=Tenant&branchId=" + booksA.branch()), b).andExpect(status().isNotFound());
        refused(b, body(soldA.invoice(), "DAMAGED", null, line(soldA.line1(), "1", null)), 404,
                "RETURNS_SALES_INVOICE_NOT_FOUND");
        // A line id of A's on B's own invoice is not on that invoice.
        refused(b, body(soldB.invoice(), "DAMAGED", null, line(soldA.line1(), "1", null)), 404,
                "RETURNS_SALES_LINE_NOT_ON_INVOICE");
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).content("{\"reason\":\"x\"}")
                .header("If-Match", "\"0\""), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_RETURN_NOT_FOUND"));
        call(get(BASE + "/" + id), b).andExpect(status().isNotFound());
        call(get(BASE + "/" + id), a).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void permissionsManageAndNoAccess() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "srd-perm", "items-terms");
        Books books = books(a);
        series(a, books);
        Sold sold = invoice(a, books, "INV/P/1", "Asha", "POSTED", item(a, "Item"), null);
        String ok = body(sold.invoice(), "DAMAGED", null, line(sold.line1(), "1", null));

        mvc.perform(get(PICK)).andExpect(status().isUnauthorized());
        mvc.perform(get(PICK + "/" + sold.invoice())).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE).contentType(JSON).content(ok)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/cancel").contentType(JSON).content("{\"reason\":\"x\"}"))
                .andExpect(status().isUnauthorized());

        // OWNER (above) and BILLING_OPERATOR / PHARMACIST / BRANCH_MANAGER can write and see the picker.
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(PICK).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(PICK + "/" + sold.invoice()).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(post(BASE).contentType(JSON).header("Authorization", bearer).content(ok))
                    .andExpect(status().isCreated());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(jsonPath("$.actions[0].available")
                    .value(true));
        }
        // Everyone else is refused on every write endpoint.
        for (String role : new String[] { "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(PICK).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(PICK + "/" + sold.invoice()).header("Authorization", bearer))
                    .andExpect(status().isForbidden());
            mvc.perform(post(BASE).contentType(JSON).header("Authorization", bearer).content(ok))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/cancel").contentType(JSON)
                    .header("Authorization", bearer).header("If-Match", "\"0\"").content("{\"reason\":\"x\"}"))
                    .andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------------- helpers

    private void refused(SignedUp who, String body, int status, String code) throws Exception {
        ResultActions result = call(post(BASE).contentType(JSON).content(body), who).andExpect(status().is(status));
        if (code != null) {
            result.andExpect(jsonPath("$.code").value(code));
        }
    }

    private static String line(UUID salesLine, String qty, String restock) {
        return restock == null ? "{\"salesLineId\":\"%s\",\"qty\":\"%s\"}".formatted(salesLine, qty)
                : "{\"salesLineId\":\"%s\",\"qty\":\"%s\",\"restockState\":\"%s\"}".formatted(salesLine, qty, restock);
    }

    private static String body(UUID invoice, String reason, String notes, String... lines) {
        return "{\"salesInvoiceId\":\"%s\",\"reasonCode\":\"%s\",%s\"lines\":[%s]}".formatted(invoice, reason,
                notes == null ? "" : "\"notes\":\"" + notes + "\",", String.join(",", lines));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, SignedUp who) throws Exception {
        return mvc.perform(request.header("Authorization", who.bearer()));
    }

    private void series(SignedUp owner, Books books) throws Exception {
        call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"SR\",\"fyId\":\"%s\",\"prefix\":\"SR\",\"padding\":5}"
                        .formatted(books.branch(), books.fy())), owner).andExpect(status().isCreated());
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

    private UUID item(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at)
                values (?, ?, ?, true, now(), now())""", id, who.tenantId(), name));
        return id;
    }

    private UUID batch(SignedUp who, UUID branch, UUID item, String batchNo, String onHand) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, created_at,
                                       updated_at)
                    values (?, ?, ?, ?, ?, current_date + 400, 50, now(), now())""",
                    id, who.tenantId(), branch, item, batchNo);
            jdbc.update("""
                    insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                    values (?, ?, ?, cast(? as numeric), now(), now())""", id, who.tenantId(), branch, onHand);
            return null;
        });
        return id;
    }

    /** An invoice with two lines: 5 at 10 (12%: cgst 3, sgst 3, total 56) and 3 at 7.5 (5%: 0.5625 each, 23.625). */
    private Sold invoice(SignedUp who, Books books, String docNo, String customer, String status, UUID item,
            UUID batch) {
        UUID invoice = Uuids.v7();
        UUID line1 = Uuids.v7();
        UUID line2 = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date,
                           customer_name, status, grand_total, posted_at, cancelled_at, cancel_reason, created_at,
                           updated_at)
                    values (?, ?, ?, ?, ?, ?, current_date, ?, ?, 200, case when ? = 'DRAFT' then null else now() end,
                            case when ? = 'CANCELLED' then now() else null end,
                            case when ? = 'CANCELLED' then 'test' else null end, now(), now())""",
                    invoice, who.tenantId(), books.branch(), books.company(), books.fy(), docNo, customer, status,
                    status, status, status);
            jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name,
                           batch_id, batch_no, qty, rate, gst_rate, taxable, cgst, sgst, line_total, created_at,
                           updated_at)
                    values (?, ?, ?, ?, 1, ?, 'Amoxicillin 250', ?, 'AMX-01', 5, 10, 12, 50, 3, 3, 56, now(), now())""",
                    line1, who.tenantId(), books.branch(), invoice, item, batch);
            jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name,
                           batch_id, batch_no, qty, rate, gst_rate, taxable, cgst, sgst, line_total, created_at,
                           updated_at)
                    values (?, ?, ?, ?, 2, ?, 'Cetirizine 10', ?, 'AMX-01', 3, 7.5, 5, 22.5, 0.5625, 0.5625, 23.625,
                            now(), now())""",
                    line2, who.tenantId(), books.branch(), invoice, item, batch);
            return null;
        });
        return new Sold(invoice, line1, line2, batch);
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
