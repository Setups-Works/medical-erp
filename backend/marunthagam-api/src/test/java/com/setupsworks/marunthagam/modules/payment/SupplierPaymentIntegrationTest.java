package com.setupsworks.marunthagam.modules.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.payment.SupplierPaymentSupport.Books;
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
 * Supplier payments (/finance/payments, ACC-02) on PostgreSQL 17: recording with allocation, the open-amount rule (the
 * same maths as the Supplier outstanding page), exact money, idempotent replay, cheques and post-dated cheques, mark
 * cleared, final reversal, the immutability triggers, permissions, cross-tenant isolation, audit, and the effect on
 * the supplier ledger and outstanding pages. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SupplierPaymentIntegrationTest {

    private static final String BASE = "/api/v1/supplier-payments";
    private static final String TODAY = SupplierPaymentSupport.TODAY.toString();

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

    private SupplierPaymentSupport fx() {
        return new SupplierPaymentSupport(jdbc);
    }

    private static String key() {
        return "k-" + UUID.randomUUID();
    }

    private static String day(int daysAgo) {
        return SupplierPaymentSupport.TODAY.minusDays(daysAgo).toString();
    }

    /** Request JSON; {@code allocations} is the JSON array text, {@code extra} more fields (with a leading comma). */
    private static String body(UUID supplier, UUID branch, String date, String amount, String mode, String allocations,
            String extra) {
        return "{\"supplierId\":\"%s\",\"branchId\":\"%s\",\"paymentDate\":\"%s\",\"amount\":\"%s\",\"modeCode\":\"%s\",\"allocations\":%s%s}"
                .formatted(supplier, branch, date, amount, mode, allocations, extra == null ? "" : extra);
    }

    private static String alloc(UUID invoice, String amount) {
        return "{\"invoiceId\":\"%s\",\"amount\":\"%s\"}".formatted(invoice, amount);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions record(SignedUp who, String key, String json) throws Exception {
        return call(post(BASE).contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key).content(json), who);
    }

    private String recordOk(SignedUp who, String json) throws Exception {
        return record(who, key(), json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions act(SignedUp who, UUID id, String verb, String version, String json) throws Exception {
        MockHttpServletRequestBuilder req = post(BASE + "/" + id + "/" + verb).contentType(MediaType.APPLICATION_JSON)
                .header("If-Match", "\"" + version + "\"");
        return call(json == null ? req : req.content(json), who);
    }

    private ResultActions ledger(SignedUp who, UUID supplier) throws Exception {
        return call(get("/api/v1/suppliers/" + supplier + "/ledger"), who);
    }

    private ResultActions outstanding(SignedUp who, UUID supplier) throws Exception {
        return call(get("/api/v1/suppliers/" + supplier + "/outstanding"), who);
    }

    // ------------------------------------------------------------------ recording

    @Test
    void recordsAPaymentAllocatedToABillAndKeepsTheRestOnAccount() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "paymain", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Alpha Distributors");
        fx.mode(owner, "BANK", "Bank transfer", true);
        UUID bill1 = fx.invoice(owner, books, books.branch(), supplier, "PI/1", day(60), "POSTED", "1000");
        UUID bill2 = fx.invoice(owner, books, books.branch(), supplier, "PI/2", day(30), "POSTED", "2000");

        String json = record(owner, key(), body(supplier, books.branch(), TODAY, "1500.50", "BANK",
                "[" + alloc(bill1, "1000") + "," + alloc(bill2, "250.25") + "]", ",\"reference\":\"UTR 99\""))
                .andExpect(status().isCreated())
                .andExpect(header().exists("ETag"))
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith(BASE + "/")))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("PAY/")))
                .andExpect(jsonPath("$.status").value("RECORDED"))
                .andExpect(jsonPath("$.amount").value("1500.5000"))
                .andExpect(jsonPath("$.allocated").value("1250.2500"))
                .andExpect(jsonPath("$.onAccount").value("250.2500"))
                .andExpect(jsonPath("$.modeLabel").value("Bank transfer"))
                .andExpect(jsonPath("$.supplierName").value("Alpha Distributors"))
                .andExpect(jsonPath("$.pdc").value(false))
                .andExpect(jsonPath("$.allocations.length()").value(2))
                .andExpect(jsonPath("$.allocations[*].docNo").value(org.hamcrest.Matchers.containsInAnyOrder("PI/1", "PI/2")))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(json, "$.id"));

        call(get(BASE + "/" + id), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.reference").value("UTR 99"));
        call(get(BASE + "?supplierId=" + supplier), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].supplierName").value("Alpha Distributors"))
                .andExpect(jsonPath("$.totals.all").value(1)).andExpect(jsonPath("$.totals.recorded").value(1))
                .andExpect(jsonPath("$.totals.paid").value("1500.5000"))
                .andExpect(jsonPath("$.totals.onAccount").value("250.2500"));
        // One audit row, no bank or cheque numbers in it.
        Integer audited = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'SUPPLIER_PAYMENT' and action = 'CREATE' and entity_id = ?",
                Integer.class, id.toString()));
        assertThat(audited).isEqualTo(1);
    }

    @Test
    void moneyIsExactAtFourDecimals() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "paymoney", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Odd Decimals");
        fx.mode(owner, "CASH", "Cash", true);
        UUID bill = fx.invoice(owner, books, books.branch(), supplier, "PI/1", day(10), "POSTED", "0.3");

        // 0.1 + 0.2 is exactly 0.3 here: the two payments settle the bill to exactly zero.
        recordOk(owner, body(supplier, books.branch(), TODAY, "0.1", "CASH", "[" + alloc(bill, "0.1") + "]", null));
        recordOk(owner, body(supplier, books.branch(), TODAY, "0.2", "CASH", "[" + alloc(bill, "0.2") + "]", null));
        outstanding(owner, supplier).andExpect(status().isOk()).andExpect(jsonPath("$.bills.length()").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("NIL"))
                .andExpect(jsonPath("$.totals.payments").value("0.3000"));
        // One more 0.0001 cannot be allocated: the bill has nothing open.
        record(owner, key(), body(supplier, books.branch(), TODAY, "1", "CASH", "[" + alloc(bill, "0.0001") + "]", null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_ALLOCATION_EXCEEDS_OPEN"));
    }

    @Test
    void refusesOverAllocationAndBillsThatCannotBePaid() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "payrules", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID second = fx.branch(owner, books, "Second shop", "SECOND");
        UUID supplier = fx.party(owner, "SUPPLIER", "Rules Supplier");
        UUID other = fx.party(owner, "SUPPLIER", "Other Supplier");
        fx.mode(owner, "BANK", "Bank transfer", true);
        UUID bill = fx.invoice(owner, books, books.branch(), supplier, "PI/1", day(20), "POSTED", "1000");
        UUID draft = fx.invoice(owner, books, books.branch(), supplier, "PI/2", day(20), "DRAFT", "500");
        UUID reversed = fx.invoice(owner, books, books.branch(), supplier, "PI/3", day(20), "REVERSED", "500");
        UUID others = fx.invoice(owner, books, books.branch(), other, "PI/4", day(20), "POSTED", "500");
        // A day later than PI/1: the debit note clears the oldest bill, and bills of one day have no fixed order.
        UUID elsewhere = fx.invoice(owner, books, second, supplier, "PI/5", day(19), "POSTED", "500");
        fx.debitNote(owner, books, books.branch(), supplier, "DN/1", day(10), "300");

        // Allocations above the payment: PAYMENT_OVER_ALLOCATED.
        record(owner, key(), body(supplier, books.branch(), TODAY, "100", "BANK", "[" + alloc(bill, "100.0001") + "]", null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_OVER_ALLOCATED"));
        // The debit note (300) already cleared part of the bill: only 700 is open.
        record(owner, key(), body(supplier, books.branch(), TODAY, "800", "BANK", "[" + alloc(bill, "700.0001") + "]", null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_ALLOCATION_EXCEEDS_OPEN"));
        for (UUID bad : new UUID[] { draft, reversed, others, UUID.randomUUID() }) {
            record(owner, key(), body(supplier, books.branch(), TODAY, "100", "BANK", "[" + alloc(bad, "10") + "]", null))
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_INVOICE_INVALID"));
        }
        record(owner, key(), body(supplier, books.branch(), TODAY, "100", "BANK", "[" + alloc(elsewhere, "10") + "]", null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_INVOICE_BRANCH_MISMATCH"));
        record(owner, key(), body(supplier, books.branch(), TODAY, "100", "BANK",
                "[" + alloc(bill, "10") + "," + alloc(bill, "20") + "]", null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_DUPLICATE_INVOICE"));

        // The open amount is exactly 700: allocating all of it works, then nothing more can go to the bill.
        recordOk(owner, body(supplier, books.branch(), TODAY, "700", "BANK", "[" + alloc(bill, "700") + "]", null));
        record(owner, key(), body(supplier, books.branch(), TODAY, "1", "BANK", "[" + alloc(bill, "0.0001") + "]", null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_ALLOCATION_EXCEEDS_OPEN"));

        // Field rules.
        record(owner, key(), body(supplier, books.branch(), TODAY, "0", "BANK", "[]", null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        record(owner, key(), body(supplier, books.branch(), TODAY, "10.12345", "BANK", "[]", null))
                .andExpect(status().isBadRequest());
        record(owner, key(), body(supplier, books.branch(), TODAY, "-5", "BANK", "[]", null))
                .andExpect(status().isBadRequest());
        record(owner, key(), body(supplier, books.branch(), LocalDate.parse(TODAY).plusDays(1).toString(), "10", "BANK",
                "[]", null)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_DATE_INVALID"));
        record(owner, key(), body(supplier, books.branch(), TODAY, "10", "NOPE", "[]", null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_MODE_UNKNOWN"));
        record(owner, key(), body(UUID.randomUUID(), books.branch(), TODAY, "10", "BANK", "[]", null))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PAYMENT_SUPPLIER_NOT_FOUND"));
        record(owner, key(), body(supplier, UUID.randomUUID(), TODAY, "10", "BANK", "[]", null))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PAYMENT_BRANCH_NOT_FOUND"));
        // No Idempotency-Key at all.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON)
                .content(body(supplier, books.branch(), TODAY, "10", "BANK", "[]", null)), owner)
                .andExpect(status().isBadRequest());
    }

    @Test
    void anInactiveModeIsNotOfferedAndNumbersNeedASeries() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "paymode", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, false);
        UUID supplier = fx.party(owner, "SUPPLIER", "No Series");
        fx.mode(owner, "BANK", "Bank transfer", true);
        fx.mode(owner, "OLD", "Old mode", false);

        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.modes.length()").value(1)).andExpect(jsonPath("$.modes[0].code").value("BANK"))
                .andExpect(jsonPath("$.modes[0].cheque").value(false))
                .andExpect(jsonPath("$.chequeModesConfigured").value(false))
                .andExpect(jsonPath("$.branches.length()").value(1));
        record(owner, key(), body(supplier, books.branch(), TODAY, "10", "OLD", "[]", null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_MODE_UNKNOWN"));
        record(owner, key(), body(supplier, books.branch(), TODAY, "10", "BANK", "[]", null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"));
        // The failed payment left nothing behind.
        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(0));
    }

    // ------------------------------------------------------------------ idempotency

    @Test
    void aReplayReturnsTheOriginalAndADifferentBodyIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "payidem", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Replay Supplier");
        fx.mode(owner, "BANK", "Bank transfer", true);
        String k = key();
        String json = body(supplier, books.branch(), TODAY, "10", "BANK", "[]", null);

        String first = record(owner, k, json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String again = record(owner, k, json).andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true")).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(again, "$.id")).isEqualTo(JsonPath.<String>read(first, "$.id"));
        record(owner, k, body(supplier, books.branch(), TODAY, "11", "BANK", "[]", null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(1));
    }

    // ------------------------------------------------------------------ cheques

    @Test
    void chequeDetailsAreAllOrNoneAndAPostDatedChequeIsPendingUntilCleared() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "paycheque", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Cheque Supplier");
        fx.mode(owner, "CHQ", "Cheque", true);
        String future = LocalDate.parse(TODAY).plusDays(30).toString();

        record(owner, key(), body(supplier, books.branch(), TODAY, "10", "CHQ", "[]", ",\"chequeNo\":\"000123\""))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_CHEQUE_INVALID"));
        record(owner, key(), body(supplier, books.branch(), TODAY, "10", "CHQ", "[]",
                ",\"chequeNo\":\"000123\",\"chequeDate\":\"" + LocalDate.parse(TODAY).plusDays(4000) + "\",\"chequeBank\":\"Test Bank\""))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_CHEQUE_INVALID"));

        String json = record(owner, key(), body(supplier, books.branch(), TODAY, "250", "CHQ", "[]",
                ",\"chequeNo\":\"000123\",\"chequeDate\":\"" + future + "\",\"chequeBank\":\"Test Bank\""))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.pdc").value(true))
                .andExpect(jsonPath("$.pendingClearance").value(true)).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(json, "$.id"));
        call(get(BASE + "?status=RECORDED"), owner).andExpect(jsonPath("$.totals.pendingClearanceCount").value(1))
                .andExpect(jsonPath("$.totals.pendingClearanceAmount").value("250.0000"));
        // A RECORDED post-dated cheque counts as paid from its payment date (default).
        ledger(owner, supplier).andExpect(jsonPath("$.entries[0].docType").value("PAYMENT"))
                .andExpect(jsonPath("$.totals.payments").value("250.0000"));

        act(owner, id, "clear", "0", null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLEARED"))
                .andExpect(jsonPath("$.pendingClearance").value(false)).andExpect(header().string("ETag", "\"1\""));
        act(owner, id, "clear", "1", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_STATE_INVALID"));

        // A payment with no cheque cannot be "cleared".
        UUID cash = UUID.fromString(JsonPath.read(recordOk(owner, body(supplier, books.branch(), TODAY, "5", "CHQ", "[]",
                ",\"chequeNo\":\"1\",\"chequeDate\":\"" + TODAY + "\",\"chequeBank\":\"B\"")), "$.id"));
        fx.mode(owner, "CASH", "Cash", true);
        UUID noCheque = UUID.fromString(JsonPath.read(recordOk(owner, body(supplier, books.branch(), TODAY, "5", "CASH", "[]", null)), "$.id"));
        act(owner, noCheque, "clear", "0", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_STATE_INVALID"));
        act(owner, cash, "clear", "7", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(BASE + "/" + cash + "/clear"), owner).andExpect(status().isPreconditionRequired());
    }

    // ------------------------------------------------------------------ reversal

    private String voucher(SignedUp owner) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select string_agg(l.name || ' ' || e.side || ' ' || e.amount::text, '; ' order by e.line_no) "
                        + "from voucher_entry e join ledger_account l on l.id = e.ledger_id", String.class));
    }

    @Test
    void reversalIsFinalAndRestoresTheBill() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "payrev", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Reverse Supplier");
        fx.mode(owner, "BANK", "Bank transfer", true);
        UUID bill = fx.invoice(owner, books, books.branch(), supplier, "PI/1", day(20), "POSTED", "1000");
        UUID id = UUID.fromString(JsonPath.read(recordOk(owner, body(supplier, books.branch(), TODAY, "1000", "BANK",
                "[" + alloc(bill, "1000") + "]", null)), "$.id"));
        outstanding(owner, supplier).andExpect(jsonPath("$.bills.length()").value(0));
        // The books: Dr the supplier, Cr bank (the mode is not CASH).
        assertThat(voucher(owner)).isEqualTo("Reverse Supplier DR 1000.0000; Bank Account CR 1000.0000");

        act(owner, id, "reverse", "0", "{\"reason\":\"\"}").andExpect(status().isBadRequest());
        act(owner, id, "reverse", "0", "{\"reason\":\"Wrong supplier\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED")).andExpect(jsonPath("$.reversalReason").value("Wrong supplier"));
        outstanding(owner, supplier).andExpect(jsonPath("$.bills.length()").value(1))
                .andExpect(jsonPath("$.bills[0].openAmount").value("1000.0000"))
                .andExpect(jsonPath("$.totals.payments").value("0.0000"));
        ledger(owner, supplier).andExpect(jsonPath("$.entries.length()").value(1));
        // The books mirror it: two vouchers and every ledger back to nothing.
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from voucher", Integer.class))).isEqualTo(2);
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select coalesce(sum(case side when 'DR' then amount else -amount end), 0) from voucher_entry",
                java.math.BigDecimal.class))).isEqualByComparingTo("0");
        // Final: not reversible twice, not clearable, and the bill can be paid again.
        act(owner, id, "reverse", "1", "{\"reason\":\"Again\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_STATE_INVALID"));
        act(owner, id, "clear", "1", null).andExpect(status().isConflict());
        recordOk(owner, body(supplier, books.branch(), TODAY, "1000", "BANK", "[" + alloc(bill, "1000") + "]", null));
        call(get(BASE + "?supplierId=" + supplier), owner).andExpect(jsonPath("$.totals.all").value(2))
                .andExpect(jsonPath("$.totals.reversed").value(1)).andExpect(jsonPath("$.totals.paid").value("1000.0000"));
        Integer audited = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'SUPPLIER_PAYMENT' and action = 'REVERSE'", Integer.class));
        assertThat(audited).isEqualTo(1);
    }

    @Test
    void databaseRefusesToEditOrDeleteARecordedPayment() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "paytrig", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Trigger Supplier");
        fx.mode(owner, "BANK", "Bank transfer", true);
        UUID bill = fx.invoice(owner, books, books.branch(), supplier, "PI/1", day(20), "POSTED", "1000");
        UUID id = UUID.fromString(JsonPath.read(recordOk(owner, body(supplier, books.branch(), TODAY, "500", "BANK",
                "[" + alloc(bill, "500") + "]", null)), "$.id"));

        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update supplier_payment set amount = 1 where id = ?", id))).hasMessageContaining("cannot be edited");
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("delete from supplier_payment where id = ?", id))).hasMessageContaining("never deleted");
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update supplier_payment_allocation set amount = 1 where payment_id = ?", id)))
                .hasMessageContaining("never edited");
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update supplier_payment set status = 'CLEARED', cleared_at = now(), cleared_by = ? where id = ?",
                        owner.userId(), id))).isInstanceOf(Exception.class); // not a cheque
        // The deferred total check: allocations above the amount cannot be committed even around the service.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into supplier_payment_allocation (id, tenant_id, payment_id, invoice_id, amount, created_at, updated_at)
                    values (gen_random_uuid(), ?, ?, ?, 600, now(), now())""", owner.tenantId(), id,
                    fx.invoice(owner, books, books.branch(), supplier, "PI/2", day(5), "POSTED", "900"));
            return null;
        })).isInstanceOf(Exception.class);
    }

    // ------------------------------------------------------------------ the supplier pages

    @Test
    void paymentsLowerTheLedgerAndSettleTheChosenBillBeforeFifo() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "payledger", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Ledger Supplier");
        fx.mode(owner, "BANK", "Bank transfer", true);
        UUID oldest = fx.invoice(owner, books, books.branch(), supplier, "PI/1", day(90), "POSTED", "1000");
        UUID middle = fx.invoice(owner, books, books.branch(), supplier, "PI/2", day(60), "POSTED", "2000");
        fx.invoice(owner, books, books.branch(), supplier, "PI/3", day(30), "POSTED", "3000");
        fx.debitNote(owner, books, books.branch(), supplier, "DN/1", day(20), "200");

        // 1500 to the middle bill, 100 on account.
        recordOk(owner, body(supplier, books.branch(), day(10), "1600", "BANK", "[" + alloc(middle, "1500") + "]", null));

        ledger(owner, supplier).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(5))
                .andExpect(jsonPath("$.entries[4].docType").value("PAYMENT"))
                .andExpect(jsonPath("$.entries[4].debit").value("1600.0000"))
                .andExpect(jsonPath("$.entries[4].balance").value("4200.0000"))
                .andExpect(jsonPath("$.totals.payments").value("1600.0000"))
                .andExpect(jsonPath("$.totals.debitNotes").value("200.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("4200.0000"))
                .andExpect(jsonPath("$.notes[0]").value(org.hamcrest.Matchers.containsString("Payments recorded")));
        // Allocated 1500 comes off the middle bill first; then DN 200 + 100 on account clear the oldest bill (1000 -> 700).
        outstanding(owner, supplier).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(3))
                .andExpect(jsonPath("$.bills[0].docNo").value("PI/1"))
                .andExpect(jsonPath("$.bills[0].openAmount").value("700.0000"))
                .andExpect(jsonPath("$.bills[0].paidByPayments").value("0.0000"))
                .andExpect(jsonPath("$.bills[0].settledByDebitNotes").value("300.0000"))
                .andExpect(jsonPath("$.bills[1].docNo").value("PI/2"))
                .andExpect(jsonPath("$.bills[1].paidByPayments").value("1500.0000"))
                .andExpect(jsonPath("$.bills[1].openAmount").value("500.0000"))
                .andExpect(jsonPath("$.bills[2].openAmount").value("3000.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("4200.0000"))
                .andExpect(jsonPath("$.totals.payments").value("1600.0000"))
                .andExpect(jsonPath("$.notes[0]").value(org.hamcrest.Matchers.containsString("Payments recorded")));
        // The first bill can only take what the maths says is open (700), not its full 1000.
        record(owner, key(), body(supplier, books.branch(), TODAY, "1000", "BANK", "[" + alloc(oldest, "700.0001") + "]", null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_ALLOCATION_EXCEEDS_OPEN"));
    }

    // ------------------------------------------------------------------ permissions and tenants

    @Test
    void onlyOwnerAndAccountantMayUseIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "payperm", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Perm Supplier");
        fx.mode(owner, "BANK", "Bank transfer", true);
        UUID id = UUID.fromString(JsonPath.read(recordOk(owner, body(supplier, books.branch(), TODAY, "10", "BANK", "[]", null)), "$.id"));

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key()).content("{}"))
                .andExpect(status().isUnauthorized());
        for (String role : new String[] { "AUDITOR", "BRANCH_MANAGER", "INVENTORY_MANAGER", "BILLING_OPERATOR", "PHARMACIST" }) {
            String bearer = SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, owner, role);
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key())
                    .header("Authorization", bearer)
                    .content(body(supplier, books.branch(), TODAY, "10", "BANK", "[]", null))).andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/" + id + "/reverse").contentType(MediaType.APPLICATION_JSON).header("If-Match", "\"0\"")
                    .header("Authorization", bearer).content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
        }
        String accountant = SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, owner, "ACCOUNTANT");
        mvc.perform(get(BASE).header("Authorization", accountant)).andExpect(status().isOk());
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key())
                .header("Authorization", accountant).content(body(supplier, books.branch(), TODAY, "10", "BANK", "[]", null)))
                .andExpect(status().isCreated());
    }

    @Test
    void anotherTenantSeesNothingAndCannotPayOrAllocateAcrossTenants() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "paytena", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "paytenb", "items-terms");
        SupplierPaymentSupport fx = fx();
        Books booksA = fx.books(a, true);
        Books booksB = fx.books(b, true);
        UUID supplierA = fx.party(a, "SUPPLIER", "A Supplier");
        UUID supplierB = fx.party(b, "SUPPLIER", "B Supplier");
        fx.mode(a, "BANK", "Bank transfer", true);
        fx.mode(b, "BANK", "Bank transfer", true);
        UUID billA = fx.invoice(a, booksA, booksA.branch(), supplierA, "PI/1", day(10), "POSTED", "1000");
        UUID billB = fx.invoice(b, booksB, booksB.branch(), supplierB, "PI/1", day(10), "POSTED", "1000");
        UUID paymentA = UUID.fromString(JsonPath.read(recordOk(a, body(supplierA, booksA.branch(), TODAY, "100", "BANK",
                "[" + alloc(billA, "100") + "]", null)), "$.id"));

        call(get(BASE + "/" + paymentA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?supplierId=" + supplierA), b).andExpect(jsonPath("$.totalItems").value(0));
        act(b, paymentA, "clear", "0", null).andExpect(status().isNotFound());
        act(b, paymentA, "reverse", "0", "{\"reason\":\"x\"}").andExpect(status().isNotFound());
        // B cannot pay A's supplier, use A's branch, or allocate to A's bill.
        record(b, key(), body(supplierA, booksB.branch(), TODAY, "10", "BANK", "[]", null)).andExpect(status().isNotFound());
        record(b, key(), body(supplierB, booksA.branch(), TODAY, "10", "BANK", "[]", null)).andExpect(status().isNotFound());
        record(b, key(), body(supplierB, booksB.branch(), TODAY, "10", "BANK", "[" + alloc(billA, "10") + "]", null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_INVOICE_INVALID"));
        // B's own bill is untouched by A's payment.
        outstanding(b, supplierB).andExpect(jsonPath("$.bills[0].openAmount").value("1000.0000"));
        assertThat(billB).isNotNull();
    }
}
