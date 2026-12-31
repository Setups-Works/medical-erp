package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Rate-difference notes (ACC-15): GST at the invoice's own rates and split, the room left per rate, numbers, idempotency, cancel with a mirror voucher, ledger effect, cross-tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class RateNoteIntegrationTest {

    private static final String BASE = "/api/v1/rate-notes";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void salesCreditAndPurchaseDebitNotesTakeTheInvoicesOwnGstAndStayInsideIt() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ratenote", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ratenoteb", "items-terms");
        Books books = books(a);
        series(a, books, "RCN");
        series(a, books, "RDN");
        UUID customer = party(a, "CUSTOMER", "Asha Medicals");
        UUID supplier = party(a, "SUPPLIER", "Sample Distributors");
        UUID item = item(a);
        // Sale: 1000 taxable at 5% and 500 at 12%, intra-state (CGST + SGST). Purchase: 2000 at 18%, inter-state (IGST).
        UUID sale = saleInvoice(a, books, customer, "INV/1", item, new String[][] { { "5", "1000", "0" }, { "12", "500", "0" } });
        UUID purchase = purchaseInvoice(a, books, supplier, "PUR/1", item, "18", "2000", "360");

        // The picker finds the invoice with its rates and the room left at each.
        call(get(BASE + "/invoices?side=SALE&q=asha"), a).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].docNo").value("INV/1")).andExpect(jsonPath("$[0].split").value("CGST_SGST"))
                .andExpect(jsonPath("$[0].buckets.length()").value(2)).andExpect(jsonPath("$[0].buckets[0].room").value("1000.00"));
        call(get(BASE + "/invoices/PURCHASE/" + purchase), a).andExpect(jsonPath("$.split").value("IGST")).andExpect(jsonPath("$.buckets[0].gstRate").value("18"));
        call(get(BASE + "/invoices?side=SALE&q=a"), a).andExpect(status().isBadRequest());
        call(get(BASE + "/invoices?side=NOPE"), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RATE_NOTE_SIDE_INVALID"));

        // Validation.
        String ok = "{\"side\":\"SALE\",\"invoiceId\":\"%s\",\"settleMode\":\"ADJUST_OUTSTANDING\",\"notes\":\"Rate revised after the order\",\"lines\":[{\"gstRate\":\"5\",\"taxable\":\"200.00\"}]}".formatted(sale);
        send(a, ok.replace("\"notes\":\"Rate revised after the order\"", "\"notes\":\" \"")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RATE_NOTE_REASON_INVALID"));
        send(a, ok.replace("ADJUST_OUTSTANDING", "NOPE")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RATE_NOTE_SETTLE_INVALID"));
        send(a, ok.replace("\"gstRate\":\"5\"", "\"gstRate\":\"28\"")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RATE_NOTE_RATE_NOT_ON_INVOICE"));
        send(a, ok.replace("200.00", "0")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RATE_NOTE_AMOUNT_INVALID"));
        send(a, ok.replace("200.00", "1.234")).andExpect(status().isBadRequest());
        send(a, ok.replace("200.00", "1000.01")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RATE_NOTE_EXCEEDS_INVOICE"));
        send(a, ok.replace("\"lines\":[{\"gstRate\":\"5\",\"taxable\":\"200.00\"}]", "\"lines\":[]")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RATE_NOTE_LINES_REQUIRED"));
        send(a, ok.replace("\"lines\":[{", "\"lines\":[{\"gstRate\":\"5\",\"taxable\":\"1\"},{")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RATE_NOTE_RATE_DUPLICATE"));
        send(a, ok.replace(sale.toString(), UUID.randomUUID().toString())).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RATE_NOTE_INVOICE_NOT_FOUND"));

        // A credit note to the customer: 200 at 5% = 10 tax, split 5 + 5, total 210; numbered RCN; the room drops.
        UUID key = UUID.randomUUID();
        String made = mvc.perform(post(BASE).header("Authorization", a.bearer()).header("Idempotency-Key", key.toString()).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.note.kind").value("CREDIT")).andExpect(jsonPath("$.note.docNo").value(org.hamcrest.Matchers.startsWith("RCN"))).andExpect(jsonPath("$.note.taxable").value("200.00")).andExpect(jsonPath("$.note.tax").value("10.00"))
                .andExpect(jsonPath("$.note.grandTotal").value("210.00")).andExpect(jsonPath("$.lines[0].cgst").value("5.00")).andExpect(jsonPath("$.lines[0].sgst").value("5.00")).andExpect(jsonPath("$.lines[0].igst").value("0.00"))
                .andExpect(jsonPath("$.note.status").value("POSTED")).andReturn().getResponse().getContentAsString();
        String noteId = JsonPath.read(made, "$.note.id");
        mvc.perform(post(BASE).header("Authorization", a.bearer()).header("Idempotency-Key", key.toString()).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isOk()).andExpect(jsonPath("$.note.id").value(noteId));
        call(get(BASE + "/invoices/SALE/" + sale), a).andExpect(jsonPath("$.buckets[0].noted").value("200.00")).andExpect(jsonPath("$.buckets[0].room").value("800.00"));
        send(a, ok.replace("200.00", "800.01")).andExpect(status().isUnprocessableEntity());
        // The books posted a voucher: Dr discount allowed 200 + output CGST 5 + SGST 5, Cr customer 210.
        assertThat(count(a, "select count(*) from voucher where source_type = 'CREDIT_NOTE' and source_id = '" + noteId + "'")).isEqualTo(1);
        assertThat(sum(a, "CREDIT_NOTE", noteId, "DR")).isEqualTo("210.00");
        assertThat(count(a, "select count(*) from voucher_entry e join voucher v on v.id = e.voucher_id join ledger_account l on l.id = e.ledger_id where v.source_id = '" + noteId + "' and l.system_code = 'DISCOUNT_ALLOWED' and e.side = 'DR'")).isEqualTo(1);

        // A debit note to the supplier on an inter-state purchase: 500 at 18% = 90 IGST, total 590, numbered RDN.
        String debit = "{\"side\":\"PURCHASE\",\"invoiceId\":\"%s\",\"notes\":\"Supplier billed the old rate\",\"lines\":[{\"gstRate\":\"18\",\"taxable\":\"500\"}]}".formatted(purchase);
        String debitMade = send(a, debit).andExpect(status().isCreated()).andExpect(jsonPath("$.note.kind").value("DEBIT")).andExpect(jsonPath("$.note.docNo").value(org.hamcrest.Matchers.startsWith("RDN"))).andExpect(jsonPath("$.lines[0].igst").value("90.00"))
                .andExpect(jsonPath("$.lines[0].cgst").value("0.00")).andExpect(jsonPath("$.note.grandTotal").value("590.00")).andReturn().getResponse().getContentAsString();
        String debitId = JsonPath.read(debitMade, "$.note.id");
        assertThat(sum(a, "DEBIT_NOTE", debitId, "CR")).isEqualTo("590.00");
        send(a, debit.replace("500", "1600")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RATE_NOTE_EXCEEDS_INVOICE"));

        // The list, detail and filters.
        call(get(BASE), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?side=SALE"), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].partyName").value("Asha Medicals")).andExpect(jsonPath("$.items[0].invoiceNo").value("INV/1"));
        call(get(BASE + "?side=PURCHASE&q=sample"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?status=CANCELLED"), a).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?status=NOPE"), a).andExpect(status().isBadRequest());
        call(get(BASE + "?side=SALE&status=POSTED&q=asha"), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(noteId.toString()));
        call(get(BASE + "?status=CANCELLED"), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=100%25"), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?to=2000-01-01"), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?page=5"), a).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "/SALE/" + noteId), a).andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(1));

        // Cancel: needs If-Match and a reason; the mirror voucher posts and the room comes back; cancelling twice is refused.
        mvc.perform(post(BASE + "/SALE/" + noteId + "/cancel").header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isPreconditionRequired());
        cancel(a, noteId, 9, "{\"reason\":\"x\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        cancel(a, noteId, 0, "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        cancel(a, noteId, 0, "{\"reason\":\"Raised on the wrong invoice\"}").andExpect(status().isOk()).andExpect(jsonPath("$.note.status").value("CANCELLED")).andExpect(jsonPath("$.note.cancelReason").value("Raised on the wrong invoice"));
        cancel(a, noteId, 1, "{\"reason\":\"again\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RATE_NOTE_NOT_POSTED"));
        assertThat(count(a, "select count(*) from voucher where source_id = '" + noteId + "'")).isEqualTo(2);
        call(get(BASE + "/invoices/SALE/" + sale), a).andExpect(jsonPath("$.buckets[0].noted").value("0.00"));

        // Another business sees and changes nothing.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/SALE/" + noteId), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RATE_NOTE_NOT_FOUND"));
        call(get(BASE + "/invoices/SALE/" + sale), b).andExpect(status().isNotFound());
        cancel(b, debitId, 0, "{\"reason\":\"x\"}").andExpect(status().isNotFound());
        send(b, ok).andExpect(status().isNotFound());
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())",
                    books.company(), who.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())",
                    books.branch(), who.tenantId(), books.company());
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())", books.fy(), who.tenantId(),
                    books.company());
            return null;
        });
        return books;
    }

    private void series(SignedUp who, Books books, String type) throws Exception {
        mvc.perform(post("/api/v1/number-series").header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}".formatted(books.branch(), type, books.fy(), type))).andExpect(status().isCreated());
    }

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, ?, ?, true, ?, ?)", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private UUID item(SignedUp who) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Sample', true, now(), now())", id, who.tenantId()));
        return id;
    }

    /** Lines are {gst rate, taxable, igst}: a line with igst above 0 makes the invoice inter-state. */
    private UUID saleInvoice(SignedUp who, Books books, UUID customer, String docNo, UUID item, String[][] lines) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id, status, taxable_total, grand_total, posted_at, created_at, updated_at) values (?, ?, ?, ?, ?, ?, current_date - 10, ?, 'POSTED', 1500, 1600, now(), now(), now())",
                    id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo, customer);
            for (int i = 0; i < lines.length; i++) {
                jdbc.update("insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate, gst_rate, taxable, igst, line_total, created_at, updated_at) values (?, ?, ?, ?, ?, ?, 'snapshot', 1, ?::numeric, ?::numeric, ?::numeric, ?::numeric, ?::numeric, now(), now())",
                        Uuids.v7(), who.tenantId(), books.branch(), id, i + 1, item, lines[i][1], lines[i][0], lines[i][1], lines[i][2], lines[i][1]);
            }
            return null;
        });
        return id;
    }

    private UUID purchaseInvoice(SignedUp who, Books books, UUID supplier, String docNo, UUID item, String rate, String taxable, String igst) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, supplier_invoice_no, supplier_invoice_date, status, taxable_total, igst_total, grand_total, posted_at, created_at, updated_at) values (?, ?, ?, ?, ?, current_date - 10, ?, ?, current_date - 10, 'POSTED', ?::numeric, ?::numeric, ?::numeric + ?::numeric, now(), now(), now())",
                    id, who.tenantId(), books.branch(), books.fy(), docNo, supplier, "S-" + docNo, taxable, igst, taxable, igst);
            jdbc.update("insert into purchase_line (id, tenant_id, invoice_id, line_no, item_id, qty, rate, taxable, gst_rate, igst, line_total, created_at, updated_at) values (?, ?, ?, 1, ?, 1, ?::numeric, ?::numeric, ?::numeric, ?::numeric, ?::numeric + ?::numeric, now(), now())",
                    Uuids.v7(), who.tenantId(), id, item, taxable, taxable, rate, igst, taxable, igst);
            return null;
        });
        return id;
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    private String sum(SignedUp who, String source, String id, String side) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject("select coalesce(sum(e.amount), 0)::numeric(18,2)::text from voucher_entry e join voucher v on v.id = e.voucher_id where v.source_type = '" + source + "' and v.source_id = '" + id
                + "' and v.voucher_type not like '%_REVERSAL' and e.side = '" + side + "'", String.class));
    }

    private ResultActions send(SignedUp who, String json) throws Exception {
        return mvc.perform(post(BASE).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions cancel(SignedUp who, String id, long version, String json) throws Exception {
        String side = id.equals("") ? "SALE" : "SALE";
        return mvc.perform(post(BASE + "/" + side + "/" + id + "/cancel").header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
