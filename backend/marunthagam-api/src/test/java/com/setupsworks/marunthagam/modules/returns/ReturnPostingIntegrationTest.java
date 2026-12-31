package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Posting draft returns (RET-01 to RET-03) on PostgreSQL 17: stock, the debit or credit note, the voucher, replays, every
 * refusal (and that a refusal leaves nothing behind), permissions and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ReturnPostingIntegrationTest {

    private static final String PR = "/api/v1/purchase-returns";
    private static final String SR = "/api/v1/sales-returns";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    com.setupsworks.marunthagam.modules.taxation.repository.GstReturnRepository gst;

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    private record Shop(SignedUp owner, Books books, UUID item, UUID batch) {
    }

    // ---------------------------------------------------------------- purchase returns

    @Test
    void postingAPurchaseReturnMovesStockRaisesTheDebitNoteAndPostsTheVoucherOnce() throws Exception {
        Shop shop = shop("rp-pr");
        UUID supplier = party(shop.owner(), "SUPPLIER", "Alpha Distributors");
        bought(shop, supplier, false);
        String id = purchaseDraft(shop, supplier, "2");
        String key = UUID.randomUUID().toString();

        call(postPurchase(id, "0").header("Idempotency-Key", key), shop.owner()).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.lines[0].gstRate").value("12.0000"))
                .andExpect(jsonPath("$.cgstTotal").value("1.2000"))
                .andExpect(jsonPath("$.sgstTotal").value("1.2000"))
                .andExpect(jsonPath("$.igstTotal").value("0.0000"))
                .andExpect(jsonPath("$.grandTotal").value("22.4000"));
        // The same key answers the same posted return and changes nothing; without it the return is simply not a draft.
        call(postPurchase(id, "0").header("Idempotency-Key", key), shop.owner()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"));
        call(postPurchase(id, "1"), shop.owner()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_NOT_POSTABLE"));
        call(post(PR + "/" + id + "/cancel").contentType(JSON).content("{\"reason\":\"x\"}")
                .header("If-Match", "\"1\""), shop.owner()).andExpect(status().isConflict());

        assertThat(one(shop, "select qty::text from stock_balance where batch_id = ?", shop.batch())).isEqualTo("8.0000");
        assertThat(one(shop, "select count(*)::text || ' ' || sum(qty_change)::numeric(14,2)::text from inventory_movement "
                + "where batch_id = ? and movement_type = 'PURCHASE_RETURN'", shop.batch())).isEqualTo("1 -2.00");
        UUID returnId = UUID.fromString(id);
        assertThat(one(shop, "select count(*)::text || ' ' || max(status) || ' ' || max(grand_total)::text "
                + "from purchase_debit_note where return_id = ?", returnId)).isEqualTo("1 POSTED 22.4000");
        assertThat(one(shop, "select count(*)::text from voucher where source_id = "
                + "(select id from purchase_debit_note where return_id = ?)", returnId)).isEqualTo("1");
        assertThat(one(shop, "select count(*)::text from audit_log where entity_type = 'PURCHASE_RETURN' "
                + "and entity_id = ?", id)).isEqualTo("2");
    }

    @Test
    void anInterStatePurchaseIsReturnedWithIgst() throws Exception {
        Shop shop = shop("rp-igst");
        UUID supplier = party(shop.owner(), "SUPPLIER", "Far Distributors");
        bought(shop, supplier, true);
        String id = purchaseDraft(shop, supplier, "2");
        call(postPurchase(id, "0"), shop.owner()).andExpect(status().isOk())
                .andExpect(jsonPath("$.cgstTotal").value("0.0000"))
                .andExpect(jsonPath("$.igstTotal").value("2.4000"))
                .andExpect(jsonPath("$.grandTotal").value("22.4000"));
    }

    @Test
    void aRefusedPurchaseReturnLeavesStockNotesAndTheDraftAsTheyWere() throws Exception {
        Shop shop = shop("rp-no");
        UUID supplier = party(shop.owner(), "SUPPLIER", "Alpha Distributors");
        UUID stranger = party(shop.owner(), "SUPPLIER", "Beta Pharma");
        bought(shop, supplier, false);

        // Never bought from this supplier: its GST is unknown.
        String unknown = purchaseDraft(shop, stranger, "1");
        call(postPurchase(unknown, "0"), shop.owner()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_BATCH_NOT_BOUGHT"));
        call(postPurchase(unknown, "7"), shop.owner()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));

        // The stock was sold after the draft was saved.
        String late = purchaseDraft(shop, supplier, "6");
        TenantContext.callAs(shop.owner().tenantId(), shop.owner().userId(),
                () -> jdbc.update("update stock_balance set qty = 5 where batch_id = ?", shop.batch()));
        call(postPurchase(late, "0"), shop.owner()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_INSUFFICIENT_STOCK"));

        call(get(PR + "/" + late), shop.owner()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.cgstTotal").value("0.0000"));
        assertThat(one(shop, "select qty::text from stock_balance where batch_id = ?", shop.batch())).isEqualTo("5.0000");
        assertThat(one(shop, "select count(*)::text from inventory_movement where batch_id = ?", shop.batch()))
                .isEqualTo("0");
        assertThat(one(shop, "select count(*)::text from purchase_debit_note where return_id = ?",
                UUID.fromString(late))).isEqualTo("0");
    }

    @Test
    void aPurchaseReturnOverTheApprovalValueWaitsAndTheRequestIsKept() throws Exception {
        Shop shop = shop("rp-appr");
        UUID supplier = party(shop.owner(), "SUPPLIER", "Alpha Distributors");
        bought(shop, supplier, false);
        String id = purchaseDraft(shop, supplier, "2");
        call(put("/api/v1/approvals/rules/RETURN").header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"enabled\":true,\"threshold\":\"1\",\"allowSelfApproval\":false}"), shop.owner())
                .andExpect(status().isOk());
        call(postPurchase(id, "0"), shop.owner()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_APPROVAL_PENDING"));
        call(get("/api/v1/approvals?type=RETURN"), shop.owner()).andExpect(jsonPath("$.totalItems").value(1));
        assertThat(one(shop, "select qty::text from stock_balance where batch_id = ?", shop.batch())).isEqualTo("10.0000");
    }

    @Test
    void anotherTenantAndAPersonWithoutPermissionCannotPost() throws Exception {
        Shop a = shop("rp-a");
        Shop b = shop("rp-b");
        UUID supplier = party(a.owner(), "SUPPLIER", "Alpha Distributors");
        bought(a, supplier, false);
        String purchase = purchaseDraft(a, supplier, "1");
        Sold sold = invoice(a, null, LocalDate.now(), "INV/A/1");
        String sales = salesDraft(a, sold, line(sold.line1(), "1", "SALEABLE"));

        call(postPurchase(purchase, "0"), b.owner()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_PURCHASE_RETURN_NOT_FOUND"));
        call(postSales(sales, "REFUND", "0"), b.owner()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_SALES_RETURN_NOT_FOUND"));
        String accountant = staff(a.owner(), "ACCOUNTANT", a.books().branch());
        mvc.perform(postPurchase(purchase, "0").header("Authorization", accountant)).andExpect(status().isForbidden());
        mvc.perform(postSales(sales, "REFUND", "0").header("Authorization", accountant))
                .andExpect(status().isForbidden());
        mvc.perform(postPurchase(purchase, "0")).andExpect(status().isUnauthorized());
        mvc.perform(postSales(sales, "REFUND", "0")).andExpect(status().isUnauthorized());
        call(get(PR + "/" + purchase), a.owner()).andExpect(jsonPath("$.status").value("DRAFT"));
        call(get(SR + "/" + sales), a.owner()).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    // ---------------------------------------------------------------- sales returns

    @Test
    void postingASalesReturnRestocksOnlySaleableLinesAndRaisesTheCreditNoteOnce() throws Exception {
        Shop shop = shop("rp-sr");
        Sold sold = invoice(shop, null, LocalDate.now(), "INV/1");
        String id = salesDraft(shop, sold, line(sold.line1(), "2", "SALEABLE"), line(sold.line2(), "1", "NOT_SALEABLE"));

        call(postSales(id, "NOPE", "0"), shop.owner()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SETTLE_MODE_INVALID"));
        call(postSales(id, "CARRY_FORWARD", "0"), shop.owner()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_SETTLE_NEEDS_CUSTOMER"));

        String key = UUID.randomUUID().toString();
        call(postSales(id, "REFUND", "0").header("Idempotency-Key", key), shop.owner()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"));
        call(postSales(id, "REFUND", "0").header("Idempotency-Key", key), shop.owner()).andExpect(status().isOk());
        call(postSales(id, "REFUND", "1"), shop.owner()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_NOT_POSTABLE"));

        assertThat(one(shop, "select qty::text from stock_balance where batch_id = ?", shop.batch())).isEqualTo("12.0000");
        assertThat(one(shop, "select count(*)::text || ' ' || sum(qty_change)::numeric(14,2)::text from inventory_movement "
                + "where batch_id = ? and movement_type = 'SALES_RETURN'", shop.batch())).isEqualTo("1 2.00");
        UUID returnId = UUID.fromString(id);
        assertThat(one(shop, "select count(*)::text || ' ' || max(status) || ' ' || max(settle_mode) "
                + "from sales_credit_note where sales_return_id = ?", returnId)).isEqualTo("1 POSTED REFUND");
        // The note is worth what the invoice charged for the quantity returned: 2 of 5 (22.40) and 1 of 3 (7.875).
        assertThat(one(shop, "select grand_total::text from sales_credit_note where sales_return_id = ?", returnId))
                .isEqualTo("30.2750");
        assertThat(one(shop, "select count(*)::text from voucher where source_id = "
                + "(select id from sales_credit_note where sales_return_id = ?)", returnId)).isEqualTo("1");
    }

    @Test
    void aCustomerWithAnAccountCanCarryTheCreditForward() throws Exception {
        Shop shop = shop("rp-cf");
        UUID customer = party(shop.owner(), "CUSTOMER", "Asha Customer");
        Sold sold = invoice(shop, customer, LocalDate.now(), "INV/1");
        String id = salesDraft(shop, sold, line(sold.line1(), "1", "SALEABLE"));
        call(postSales(id, "CARRY_FORWARD", "0"), shop.owner()).andExpect(status().isOk());
        assertThat(one(shop, "select settle_mode from sales_credit_note where sales_return_id = ?",
                UUID.fromString(id))).isEqualTo("CARRY_FORWARD");
    }

    /** The credit is in paise, the note is rounded to it, and the customer's account stays as it was. */
    @Test
    void anExchangeKeepsTheValueForTheNextBillOnce() throws Exception {
        Shop shop = shop("rp-ex");
        UUID customer = party(shop.owner(), "CUSTOMER", "Asha Customer");
        Sold sold = invoice(shop, customer, LocalDate.now(), "INV/1");
        String id = salesDraft(shop, sold, line(sold.line2(), "1", "NOT_SALEABLE"));
        String key = UUID.randomUUID().toString();
        for (int i = 0; i < 2; i++) {
            call(postSales(id, "EXCHANGE", "0").header("Idempotency-Key", key), shop.owner()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.exchange.value").value("7.8800"))
                    .andExpect(jsonPath("$.exchange.code").isNotEmpty());
        }
        assertThat(one(shop, "select grand_total::text || ' ' || round_off::text from sales_credit_note where sales_return_id = ?",
                UUID.fromString(id))).isEqualTo("7.8800 0.0050");
        assertThat(one(shop, "select count(*)::text || ' ' || sum(balance)::text from gift_voucher where party_id = ?", customer))
                .isEqualTo("1 7.8800");
        assertThat(one(shop, "select count(*)::text from ledger_account where code like 'CUS-%' and tenant_id = ?", shop.owner().tenantId()))
                .isEqualTo("0");
    }

    @Test
    void anUninspectedOrTooLateSalesReturnIsRefused() throws Exception {
        Shop shop = shop("rp-late");
        Sold sold = invoice(shop, null, LocalDate.now(), "INV/1");
        String pending = salesDraft(shop, sold, line(sold.line1(), "1", null));
        call(postSales(pending, "REFUND", "0"), shop.owner()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_PENDING"));

        Sold old = invoice(shop, null, LocalDate.now().minusYears(3), "INV/OLD");
        String late = salesDraft(shop, old, line(old.line1(), "1", "SALEABLE"));
        call(postSales(late, "REFUND", "0"), shop.owner()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_TOO_LATE"));
        assertThat(one(shop, "select qty::text from stock_balance where batch_id = ?", shop.batch())).isEqualTo("10.0000");
    }

    // ---------------------------------------------------------------- without the bill (RET-09)

    @Test
    void aReturnWithoutTheBillIsOffUntilTheShopTurnsItOnAndThenCarriesNoGst() throws Exception {
        Shop shop = shop("rp-nobill");
        otc(shop, "expiry_date = current_date + 400, mrp = 11");
        invoice(shop, null, LocalDate.now(), "INV/1");
        otc(shop, "expiry_date = current_date + 400, mrp = 11");
        call(goods(shop, "amox"), shop.owner()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_NO_BILL_OFF"));
        call(noBill(shop, "1", true), shop.owner()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_NO_BILL_OFF"));
        call(get(SR + "/options"), shop.owner()).andExpect(jsonPath("$.noBillAllowed").value(false)).andExpect(jsonPath("$.noBillDays").value(7))
                .andExpect(jsonPath("$.branches[0].id").value(shop.books().branch().toString()));

        allowNoBill(shop);
        // The last sale line of the batch was 5 for 56: 11.20 each, but the MRP is 11.
        call(goods(shop, "amx-01"), shop.owner()).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].available").value("8.0000")).andExpect(jsonPath("$.items[0].refundEach").value("11.0000"))
                .andExpect(jsonPath("$.items[0].problem").doesNotExist());
        call(noBill(shop, "1", false), shop.owner()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RETURNS_NO_BILL_NOT_SEALED"));
        call(noBill(shop, "9", true), shop.owner()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_QTY_EXCEEDS_SOLD"));

        String key = UUID.randomUUID().toString();
        String id = created(call(noBill(shop, "2", true).header("Idempotency-Key", key), shop.owner()).andExpect(jsonPath("$.noBill").value(true))
                .andExpect(jsonPath("$.net").value("22.0000")).andExpect(jsonPath("$.cgstTotal").value("0.0000")));
        call(noBill(shop, "2", true).header("Idempotency-Key", key), shop.owner()).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        call(goods(shop, "amox"), shop.owner()).andExpect(jsonPath("$.items[0].available").value("6.0000"));

        // Whoever takes it in is not the one who pays it out.
        String clerk = staff(shop.owner(), "PHARMACIST", shop.books().branch());
        mvc.perform(postSales(id, "REFUND", "0").header("Authorization", clerk)).andExpect(status().isForbidden());
        call(postSales(id, "CARRY_FORWARD", "0"), shop.owner()).andExpect(jsonPath("$.code").value("RETURNS_SETTLE_NEEDS_CUSTOMER"));
        call(postSales(id, "REFUND", "0"), shop.owner()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("POSTED"));
        UUID returnId = UUID.fromString(id);
        assertThat(one(shop, "select qty::text from stock_balance where batch_id = ?", shop.batch())).isEqualTo("12.0000");
        assertThat(one(shop, "select grand_total::text || ' ' || (cgst_total + sgst_total + igst_total)::text || ' ' || (sales_invoice_id is null)::text "
                + "from sales_credit_note where sales_return_id = ?", returnId)).isEqualTo("22.0000 0.0000 true");
        assertThat(one(shop, "select count(*)::text from voucher where source_id = "
                + "(select id from sales_credit_note where sales_return_id = ?)", returnId)).isEqualTo("1");
        // It is no GST credit note, so no GST return reports it.
        assertThat(TenantContext.callAs(shop.owner().tenantId(), shop.owner().userId(), () -> gst.outward(shop.owner().tenantId(), shop.books().company(),
                LocalDate.now().minusDays(1), LocalDate.now())).stream().filter(com.setupsworks.marunthagam.modules.taxation.repository.GstReturnRepository.OutwardLine::isNote)).isEmpty();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAs(shop.owner().tenantId(), shop.owner().userId(),
                () -> jdbc.update("update sales_return set cgst_total = 1 where id = ?", returnId)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void withoutTheBillOnlyWhatWasSoldLatelyAndNeedsNoPrescriptionComesBack() throws Exception {
        Shop shop = shop("rp-nobill-no");
        allowNoBill(shop);
        call(noBill(shop, "1", true), shop.owner()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_NO_BILL_NOT_SOLD_HERE"));
        invoice(shop, null, LocalDate.now().minusDays(8), "INV/OLD");
        otc(shop, "expiry_date = current_date + 400");
        call(noBill(shop, "1", true), shop.owner()).andExpect(jsonPath("$.code").value("RETURNS_NO_BILL_NOT_SOLD_HERE"));
        invoice(shop, null, LocalDate.now(), "INV/NEW");
        otc(shop, "expiry_date = current_date - 1");
        refused(shop, "it has expired.");
        otc(shop, "expiry_date = current_date + 400, schedule_code = 'H'");
        refused(shop, "only medicines sold without a prescription can come back. Ask for the bill.");
        otc(shop, "schedule_code = null");
        UUID cold = Uuids.v7();
        SignedUp who = shop.owner();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into storage_condition (id, tenant_id, name, cold_chain, created_at, updated_at) values (?, ?, 'Fridge', true, now(), now())", cold, who.tenantId());
            return jdbc.update("update item set storage_condition_id = ? where id = ?", cold, shop.item());
        });
        refused(shop, "it needs cold storage, so it can't come back.");
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("update item set storage_condition_id = null, schedule = null where id = ?", shop.item()));
        refused(shop, "only medicines sold without a prescription can come back. Ask for the bill.");
        assertThat(one(shop, "select count(*)::text from sales_return where tenant_id = ?", who.tenantId())).isEqualTo("0");
    }

    @Test
    void withoutTheBillAnotherTenantSeesAndTakesNothing() throws Exception {
        Shop a = shop("rp-nobill-a");
        Shop b = shop("rp-nobill-b");
        allowNoBill(a);
        allowNoBill(b);
        invoice(a, null, LocalDate.now(), "INV/A");
        otc(a, "expiry_date = current_date + 400");
        call(goods(a, "amox"), b.owner()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RETURNS_SALES_BRANCH_NOT_FOUND"));
        call(goods(b, "amox"), b.owner()).andExpect(jsonPath("$.items.length()").value(0));
        call(noBill(a, "1", true), b.owner()).andExpect(status().isNotFound());
        call(noBill(new Shop(b.owner(), b.books(), a.item(), a.batch()), "1", true), b.owner()).andExpect(jsonPath("$.code").value("RETURNS_NO_BILL_NOT_SOLD_HERE"));
        String accountant = staff(a.owner(), "ACCOUNTANT", a.books().branch());
        mvc.perform(goods(a, "amox").header("Authorization", accountant)).andExpect(status().isForbidden());
        mvc.perform(noBill(a, "1", true).header("Authorization", accountant)).andExpect(status().isForbidden());
        mvc.perform(goods(a, "amox")).andExpect(status().isUnauthorized());
    }

    private void refused(Shop shop, String why) throws Exception {
        call(goods(shop, "amox"), shop.owner()).andExpect(jsonPath("$.items[0].problem").value(why));
        call(noBill(shop, "1", true), shop.owner()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_NO_BILL_NOT_ALLOWED"));
    }

    private void allowNoBill(Shop shop) {
        SignedUp who = shop.owner();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'returns.no_bill_allowed', 'true', now())", who.tenantId()));
    }

    /** The medicine needs no prescription, and the bills made so far say this about its batch. */
    private void otc(Shop shop, String soldLines) {
        SignedUp who = shop.owner();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("update item set schedule = 'OTC', rx_required = false where id = ?", shop.item());
            return jdbc.update("update sales_line set " + soldLines + " where batch_id = ?", shop.batch());
        });
    }

    private static MockHttpServletRequestBuilder goods(Shop shop, String q) {
        return get(SR + "/no-bill/goods").param("branchId", shop.books().branch().toString()).param("q", q);
    }

    private static MockHttpServletRequestBuilder noBill(Shop shop, String qty, boolean sealed) {
        return post(SR + "/no-bill").contentType(JSON).content("""
                {"branchId":"%s","customerName":"Asha","reasonCode":"WRONG_ITEM","sealed":%s,
                 "lines":[{"batchId":"%s","qty":"%s","restockState":"SALEABLE"}]}""".formatted(shop.books().branch(), sealed, shop.batch(), qty));
    }

    // ---------------------------------------------------------------- helpers

    /** A customer return of goods that can't be sold waits in damaged stock, and can then go back to the supplier from there. */
    @Test
    void returnedGoodsThatCantBeSoldWaitInDamagedStockAndGoBackToTheSupplier() throws Exception {
        Shop shop = shop("rp-damaged");
        UUID supplier = party(shop.owner(), "SUPPLIER", "Alpha Distributors");
        bought(shop, supplier, false);
        Sold sold = invoice(shop, party(shop.owner(), "CUSTOMER", "City Clinic"), LocalDate.now(), "INV/DM/1");
        String back = salesDraft(shop, sold, line(sold.line1(), "2", "NOT_SALEABLE"));
        call(postSales(back, "CARRY_FORWARD", "0"), shop.owner()).andExpect(status().isOk());
        assertThat(one(shop, "select qty::text from stock_balance where batch_id = ?", shop.batch())).isEqualTo("10.0000");
        assertThat(one(shop, "select qty::text from damaged_stock_balance where batch_id = ?", shop.batch())).isEqualTo("2.0000");

        // Three are on the shelf, but only two are damaged.
        call(damagedDraft(shop, supplier, "3"), shop.owner()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_QTY_EXCEEDS_STOCK"));
        String first = created(call(damagedDraft(shop, supplier, "2"), shop.owner()));
        String second = created(call(damagedDraft(shop, supplier, "1"), shop.owner()));
        call(postPurchase(first, "0"), shop.owner()).andExpect(status().isOk()).andExpect(jsonPath("$.fromDamaged").value(true));
        call(postPurchase(second, "0"), shop.owner()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_DAMAGED_NOT_ENOUGH"));
        assertThat(one(shop, "select qty::text from stock_balance where batch_id = ?", shop.batch())).isEqualTo("10.0000");
        assertThat(one(shop, "select qty::text from damaged_stock_balance where batch_id = ?", shop.batch())).isEqualTo("0.0000");
        assertThat(one(shop, "select string_agg(kind || ' ' || qty_change::numeric(9,1), ', ' order by occurred_at) from damaged_stock_movement where batch_id = ?", shop.batch()))
                .isEqualTo("CUSTOMER_RETURN 2.0, SUPPLIER_RETURN -2.0");
    }

    private Shop shop(String name) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, name, "items-terms");
        Books books = books(owner);
        for (String type : new String[] { "PR", "SR", "DN", "CN" }) {
            call(post("/api/v1/number-series").contentType(JSON).content(
                    "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}"
                            .formatted(books.branch(), type, books.fy(), type)), owner).andExpect(status().isCreated());
        }
        UUID item = item(owner, "Amoxicillin 250");
        return new Shop(owner, books, item, batch(owner, books.branch(), item, "AMX-01", "10"));
    }

    private UUID party(SignedUp who, String type, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, now(), now())""", id, who.tenantId(), type, name));
        return id;
    }

    /** A posted purchase of the shop's batch at 12%, billed inside the state (CGST + SGST) or from outside (IGST). */
    private void bought(Shop shop, UUID supplier, boolean interState) {
        UUID invoice = Uuids.v7();
        SignedUp who = shop.owner();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                           supplier_invoice_no, supplier_invoice_date, status, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, current_date, ?, ?, current_date, 'POSTED', now(), now(), now())""",
                    invoice, who.tenantId(), shop.books().branch(), shop.books().fy(), "PUR/" + supplier, supplier,
                    "S-1");
            jdbc.update("""
                    insert into purchase_line (id, tenant_id, invoice_id, line_no, item_id, batch_id, batch_no, qty,
                           rate, taxable, gst_rate, cgst, sgst, igst, line_total, created_at, updated_at)
                    values (?, ?, ?, 1, ?, ?, 'AMX-01', 10, 10, 100, 12, ?, ?, ?, 112, now(), now())""",
                    Uuids.v7(), who.tenantId(), invoice, shop.item(), shop.batch(), interState ? 0 : 6,
                    interState ? 0 : 6, interState ? 12 : 0);
            return null;
        });
    }

    private String purchaseDraft(Shop shop, UUID supplier, String qty) throws Exception {
        return created(call(post(PR).contentType(JSON).content(
                "{\"supplierId\":\"%s\",\"reason\":\"EXPIRED\",\"lines\":[{\"batchId\":\"%s\",\"qty\":\"%s\",\"rate\":\"10\"}]}"
                        .formatted(supplier, shop.batch(), qty)), shop.owner()));
    }

    private String salesDraft(Shop shop, Sold sold, String... lines) throws Exception {
        return created(call(post(SR).contentType(JSON).content(
                "{\"salesInvoiceId\":\"%s\",\"reasonCode\":\"DAMAGED\",\"lines\":[%s]}"
                        .formatted(sold.invoice(), String.join(",", lines))), shop.owner()));
    }

    private static MockHttpServletRequestBuilder damagedDraft(Shop shop, UUID supplier, String qty) {
        return post(PR).contentType(JSON).content(
                "{\"supplierId\":\"%s\",\"reason\":\"BREAKAGE\",\"fromDamaged\":true,\"lines\":[{\"batchId\":\"%s\",\"qty\":\"%s\",\"rate\":\"10\"}]}"
                        .formatted(supplier, shop.batch(), qty));
    }

    private static String created(ResultActions result) throws Exception {
        return JsonPath.read(result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static String line(UUID salesLine, String qty, String restock) {
        return restock == null ? "{\"salesLineId\":\"%s\",\"qty\":\"%s\"}".formatted(salesLine, qty)
                : "{\"salesLineId\":\"%s\",\"qty\":\"%s\",\"restockState\":\"%s\"}".formatted(salesLine, qty, restock);
    }

    private static MockHttpServletRequestBuilder postPurchase(String id, String version) {
        return post(PR + "/" + id + "/post").header("If-Match", "\"" + version + "\"");
    }

    private static MockHttpServletRequestBuilder postSales(String id, String settle, String version) {
        return post(SR + "/" + id + "/post").header("If-Match", "\"" + version + "\"").contentType(JSON)
                .content("{\"settleMode\":\"%s\"}".formatted(settle));
    }

    private String one(Shop shop, String sql, Object arg) {
        return TenantContext.callAs(shop.owner().tenantId(), shop.owner().userId(),
                () -> jdbc.queryForObject(sql, String.class, arg));
    }

    private record Sold(UUID invoice, UUID line1, UUID line2) {
    }

    /** A posted invoice: 5 at 10 (12%, total 56) and 3 at 7.5 (5%, total 23.625), both from the shop's batch. */
    private Sold invoice(Shop shop, UUID customer, LocalDate date, String docNo) {
        UUID invoice = Uuids.v7();
        UUID line1 = Uuids.v7();
        UUID line2 = Uuids.v7();
        SignedUp who = shop.owner();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                           customer_name, status, grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, 'Asha Customer', 'POSTED', 80, now(), now(), now())""",
                    invoice, who.tenantId(), shop.books().branch(), shop.books().company(), shop.books().fy(), docNo,
                    java.sql.Date.valueOf(date), customer);
            jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name,
                           batch_id, batch_no, qty, rate, gst_rate, taxable, cgst, sgst, line_total, created_at,
                           updated_at)
                    values (?, ?, ?, ?, 1, ?, 'Amoxicillin 250', ?, 'AMX-01', 5, 10, 12, 50, 3, 3, 56, now(), now())""",
                    line1, who.tenantId(), shop.books().branch(), invoice, shop.item(), shop.batch());
            jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name,
                           batch_id, batch_no, qty, rate, gst_rate, taxable, cgst, sgst, line_total, created_at,
                           updated_at)
                    values (?, ?, ?, ?, 2, ?, 'Cetirizine 10', ?, 'AMX-01', 3, 7.5, 5, 22.5, 0.5625, 0.5625, 23.625,
                            now(), now())""",
                    line2, who.tenantId(), shop.books().branch(), invoice, shop.item(), shop.batch());
            return null;
        });
        return new Sold(invoice, line1, line2);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, SignedUp who) throws Exception {
        return mvc.perform(request.header("Authorization", who.bearer()));
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'REGULAR', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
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
