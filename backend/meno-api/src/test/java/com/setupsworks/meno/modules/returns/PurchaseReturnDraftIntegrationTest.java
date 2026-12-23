package com.setupsworks.meno.modules.returns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
 * Draft purchase returns (/purchase/returns/new, RET-03) on PostgreSQL 17: save a draft from stock batches, every
 * refusal, no stock movement, idempotency, cancel, permissions and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.returns.purchase.max-lines=2"
})
@AutoConfigureMockMvc
class PurchaseReturnDraftIntegrationTest {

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

    @Test
    void postingSendsTheStockBackAndRaisesTheDebitNoteOnThePurchaseInvoice() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "prd-post", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "Kumar Distributors", true);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-09", "20");
        series(owner, books);
        call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"DN\",\"fyId\":\"%s\",\"prefix\":\"DN\",\"padding\":5}"
                        .formatted(books.branch(), books.fy())), owner).andExpect(status().isCreated());

        // Nothing billed this batch yet.
        String id = draft(owner, body(supplier, "EXPIRED", line(batch, "4", "10")));
        postReturn(owner, id, UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_PURCHASE_NOT_BILLED"));

        // 10 billed at 10 a unit, 12% within the state.
        UUID invoice = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, supplier_invoice_no, supplier_invoice_date, status, taxable_total, cgst_total, sgst_total, grand_total, posted_at, created_at, updated_at) values (?, ?, ?, ?, 'PI/1', current_date - 10, ?, 'S-1', current_date - 10, 'POSTED', 100, 6, 6, 112, now(), now(), now())",
                    invoice, owner.tenantId(), books.branch(), books.fy(), supplier);
            jdbc.update("insert into purchase_line (id, tenant_id, invoice_id, line_no, item_id, batch_id, qty, rate, taxable, gst_rate, cgst, sgst, line_total, created_at, updated_at) values (?, ?, ?, 1, ?, ?, 10, 10, 100, 12, 6, 6, 112, now(), now())",
                    Uuids.v7(), owner.tenantId(), invoice, item, batch);
            return null;
        });

        // Dearer than billed, then more than billed.
        String dear = draft(owner, body(supplier, "EXPIRED", line(batch, "1", "11")));
        postReturn(owner, dear, UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_PURCHASE_RATE_ABOVE_INVOICE"));
        String many = draft(owner, body(supplier, "EXPIRED", line(batch, "11", "10")));
        postReturn(owner, many, UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_PURCHASE_QTY_EXCEEDS_BILLED"));

        UUID key = UUID.randomUUID();
        postReturn(owner, id, key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.debitNoteNo").value(org.hamcrest.Matchers.startsWith("DN")))
                .andExpect(jsonPath("$.invoice.docNo").value("PI/1"))
                .andExpect(jsonPath("$.taxableTotal").value("40.0000"))
                .andExpect(jsonPath("$.cgstTotal").value("2.4000"))
                .andExpect(jsonPath("$.grandTotal").value("44.8000"));
        postReturn(owner, id, key).andExpect(status().isOk());
        assertThat(number(owner, "select qty from stock_balance where batch_id = ?", batch)).isEqualByComparingTo("16");
        assertThat(number(owner, "select sum(qty_change) from inventory_movement where source_id = ? and movement_type = 'PURCHASE_RETURN'",
                UUID.fromString(id))).isEqualByComparingTo("-4");
        assertThat(number(owner, "select count(*) from voucher v join purchase_debit_note n on n.id = v.source_id where n.return_id = ?",
                UUID.fromString(id))).isEqualByComparingTo("1");

        // What went back once can't go back again: 6 of the 10 billed are left.
        String rest = draft(owner, body(supplier, "EXPIRED", line(batch, "7", "10")));
        postReturn(owner, rest, UUID.randomUUID()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_PURCHASE_QTY_EXCEEDS_BILLED"));

        SignedUp other = CrossTenantSupport.signUp(mvc, "prd-post-other", "items-terms");
        postReturn(other, id, UUID.randomUUID()).andExpect(status().isNotFound());
    }

    private String draft(SignedUp who, String body) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(call(post(BASE).contentType(JSON).content(body), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions postReturn(SignedUp who, String id, UUID key) throws Exception {
        return call(post(BASE + "/" + id + "/post").header("If-Match", "\"0\"")
                .header("Idempotency-Key", key.toString()), who);
    }

    private java.math.BigDecimal number(SignedUp who, String sql, UUID id) {
        return TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForObject(sql, java.math.BigDecimal.class, id));
    }

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void savesADraftWithoutTouchingStockThenCancelsIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "prd-main", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "Alpha Distributors", true);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-01", "10");
        String ok = body(supplier, "EXPIRED", line(batch, "2.5", "12.3456"));

        // No series yet: a friendly 409 and nothing saved.
        call(post(BASE).contentType(JSON).content(ok), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"));
        series(owner, books);

        call(get(BASE + "/options"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.maxLines").value(2))
                .andExpect(jsonPath("$.branches[0].name").value("Main shop"));

        String key = UUID.randomUUID().toString();
        String res = call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(ok), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.lines[0].batchNo").value("AMX-01"))
                .andExpect(jsonPath("$.lines[0].qty").value("2.500"))
                .andExpect(jsonPath("$.lines[0].taxable").value("30.8640"))
                .andExpect(jsonPath("$.lines[0].cgst").value("0.0000"))
                .andExpect(jsonPath("$.grandTotal").value("30.8640"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");

        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(ok), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key)
                .content(body(party(owner, "Beta Pharma", true), "EXPIRED", line(batch, "1", "1"))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(1));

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
                .andExpect(jsonPath("$.code").value("RETURNS_CANCEL_REASON_INVALID"));
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).content(cancel).header("If-Match", "\"0\""), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Entered twice"));
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).content(cancel).header("If-Match", "\"1\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_NOT_CANCELLABLE"));
    }

    @Test
    void refusesWhatBreaksTheRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "prd-rules", "items-terms");
        Books books = books(owner);
        series(owner, books);
        UUID supplier = party(owner, "Alpha Distributors", true);
        UUID closed = party(owner, "Closed Pharma", false);
        UUID item = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), item, "AMX-01", "5");
        UUID other = batch(owner, books.branch(), item, "AMX-02", "5");
        UUID third = batch(owner, books.branch(), item, "AMX-03", "5");

        refused(owner, body(supplier, "EXPIRED"), 400, null);
        refused(owner, body(supplier, "NOPE", line(batch, "1", "1")), 400, "RETURNS_REASON_INVALID");
        refused(owner, body(supplier, "EXPIRED", line(batch, "0", "1")), 400, "RETURNS_QTY_INVALID");
        refused(owner, body(supplier, "EXPIRED", line(batch, "1", "0")), 400, "RETURNS_RATE_INVALID");
        refused(owner, body(supplier, "EXPIRED", line(batch, "1.2345", "1")), 400, null);
        refused(owner, body(supplier, "EXPIRED", line(batch, "5.001", "1")), 422, "RETURNS_QTY_EXCEEDS_STOCK");
        refused(owner, body(supplier, "EXPIRED", line(batch, "1", "1"), line(batch, "1", "1")), 422,
                "RETURNS_DUPLICATE_BATCH");
        refused(owner, body(supplier, "EXPIRED", line(batch, "1", "1"), line(other, "1", "1"),
                line(third, "1", "1")), 400, "RETURNS_TOO_MANY_LINES");
        refused(owner, body(supplier, "EXPIRED", line(UUID.randomUUID(), "1", "1")), 404, "RETURNS_BATCH_NOT_FOUND");
        refused(owner, body(closed, "EXPIRED", line(batch, "1", "1")), 422, "RETURNS_SUPPLIER_INACTIVE");
        refused(owner, body(UUID.randomUUID(), "EXPIRED", line(batch, "1", "1")), 404, "PARTY_SUPPLIER_NOT_FOUND");
        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(0));

        String bearer = staff(owner, "BILLING_OPERATOR", books.branch());
        mvc.perform(post(BASE).contentType(JSON).header("Authorization", bearer)
                .content(body(supplier, "EXPIRED", line(batch, "1", "1")))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
    }

    @Test
    void anotherTenantsBatchSupplierAndReturnAreNotFound() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "prd-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "prd-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        series(a, booksA);
        series(b, booksB);
        UUID supplierA = party(a, "Tenant A Supplier", true);
        UUID supplierB = party(b, "Tenant B Supplier", true);
        UUID batchA = batch(a, booksA.branch(), item(a, "Item A"), "A-01", "5");
        UUID batchB = batch(b, booksB.branch(), item(b, "Item B"), "B-01", "5");

        String res = call(post(BASE).contentType(JSON).content(body(supplierA, "EXPIRED", line(batchA, "1", "1"))), a)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");

        refused(b, body(supplierB, "EXPIRED", line(batchA, "1", "1")), 404, "RETURNS_BATCH_NOT_FOUND");
        refused(b, body(supplierA, "EXPIRED", line(batchB, "1", "1")), 404, "PARTY_SUPPLIER_NOT_FOUND");
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).content("{\"reason\":\"x\"}")
                .header("If-Match", "\"0\""), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_PURCHASE_RETURN_NOT_FOUND"));
        call(get(BASE + "/" + id), b).andExpect(status().isNotFound());
        call(get(BASE + "/" + id), a).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    private void refused(SignedUp who, String body, int status, String code) throws Exception {
        ResultActions result = call(post(BASE).contentType(JSON).content(body), who)
                .andExpect(status().is(status));
        if (code != null) {
            result.andExpect(jsonPath("$.code").value(code));
        }
    }

    private static String line(UUID batch, String qty, String rate) {
        return "{\"batchId\":\"%s\",\"qty\":\"%s\",\"rate\":\"%s\"}".formatted(batch, qty, rate);
    }

    private static String body(UUID supplier, String reason, String... lines) {
        return "{\"supplierId\":\"%s\",\"reason\":\"%s\",\"lines\":[%s]}".formatted(supplier, reason,
                String.join(",", lines));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, SignedUp who) throws Exception {
        return mvc.perform(request.header("Authorization", who.bearer()));
    }

    private void series(SignedUp owner, Books books) throws Exception {
        call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"PR\",\"fyId\":\"%s\",\"prefix\":\"PR\",\"padding\":5}"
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

    private UUID party(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, ?, now(), now())""", id, who.tenantId(), name, active));
        return id;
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
