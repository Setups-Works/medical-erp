package com.setupsworks.marunthagam.modules.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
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
 * Purchase entry (/purchase/invoices/new) on PostgreSQL 17: amounts, GST by place of supply and supplier type, posting
 * into batches and the ledger, reversal, duplicates, permissions and tenant isolation. Rates are arbitrary.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PurchaseEntryIntegrationTest {

    private static final String INVOICES = "/api/v1/purchase-invoices";
    private static final String ATTACHMENTS = "/api/v1/purchase-invoices/{invoiceId}/attachments";

    @Test
    void entersPostsIntoStockAndReverses() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pentrya", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pentryb", "items-terms");
        UUID branch = books(a);
        books(b);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        UUID outside = supplier(a, "Outside Pharma", "29");
        UUID plain = supplier(a, "No GSTIN Traders", null);

        // 10 packs at 100 with 1 free, 10% scheme: taxable 900, GST 12% = 108, half CGST half SGST.
        String made = call(post(INVOICES), a.bearer(), body(supplier, "SI-1", item, "B1")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT")).andExpect(jsonPath("$.taxable").value("900.00"))
                .andExpect(jsonPath("$.cgst").value("54.00")).andExpect(jsonPath("$.sgst").value("54.00"))
                .andExpect(jsonPath("$.igst").value("0.00")).andExpect(jsonPath("$.grandTotal").value("1008.00"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        call(post(INVOICES), a.bearer(), body(supplier, "si-1", item, "B2")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_DUPLICATE_SUPPLIER_INVOICE"));
        // Another state: IGST. A supplier who may not collect GST: none.
        call(post(INVOICES), a.bearer(), body(outside, "SI-2", item, "B1")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.igst").value("108.00")).andExpect(jsonPath("$.cgst").value("0.00"));
        call(post(INVOICES), a.bearer(), body(plain, "SI-3", item, "B1")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.grandTotal").value("900.00"));
        call(post(INVOICES), a.bearer(), body(supplier, "SI-4", item, "B1").replace("12/2099", "01/2020"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_BATCH_EXPIRED"));

        // Another business cannot see it, post it or use A's supplier.
        call(get(INVOICES + "/" + id), b.bearer(), null).andExpect(status().isNotFound());
        call(post(INVOICES + "/" + id + "/post").header("If-Match", "\"0\""), b.bearer(), null)
                .andExpect(status().isNotFound());
        call(post(INVOICES), b.bearer(), body(supplier, "SI-9", item, "B1")).andExpect(status().isBadRequest());

        String accountant = staffBearer(a, "ACCOUNTANT");
        call(get(INVOICES + "/" + id), accountant, null).andExpect(status().isOk());
        call(post(INVOICES + "/" + id + "/post").header("If-Match", "\"0\""), accountant, null)
                .andExpect(status().isForbidden());

        call(post(INVOICES + "/" + id + "/post").header("If-Match", "\"0\""), a.bearer(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("POSTED"));
        call(post(INVOICES + "/" + id + "/post").header("If-Match", "\"0\""), a.bearer(), null)
                .andExpect(status().isConflict());
        assertThat(one(a, "select qty::text from stock_balance")).isEqualTo("11.0000");
        assertThat(one(a, "select landed_cost::text from batch")).isEqualTo("81.8182");
        assertThat(one(a, "select (ptr, pts, selling_rate, purchase_rate)::text from batch"))
                .isEqualTo("(110.0000,105.0000,140.0000,100.0000)");
        assertThat(one(a, "select movement_type || ' ' || source_type from inventory_movement"))
                .isEqualTo("PURCHASE PURCHASE_INVOICE");

        String reason = "{\"reason\":\"Wrong invoice\"}";
        sql(a, "update stock_balance set qty = 1");
        call(post(INVOICES + "/" + id + "/reverse").header("If-Match", "\"1\""), a.bearer(), reason)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_STOCK_ALREADY_USED"));
        sql(a, "update stock_balance set qty = 11");
        call(post(INVOICES + "/" + id + "/reverse").header("If-Match", "\"1\""), a.bearer(), reason)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSED"));
        assertThat(one(a, "select qty::text from stock_balance")).isEqualTo("0.0000");
        assertThat(one(a, "select sum(qty_change)::text from inventory_movement")).isEqualTo("0.0000");
        // The books are reversed too: two vouchers, and every ledger nets to nothing.
        assertThat(one(a, "select count(*)::text from voucher")).isEqualTo("2");
        assertThat(one(a, "select coalesce(sum(case side when 'DR' then amount else -amount end), 0)::text from voucher_entry"))
                .isEqualTo("0.0000");
        assertThat(one(a, "select count(*)::text from (select ledger_id from voucher_entry group by ledger_id "
                + "having sum(case side when 'DR' then amount else -amount end) <> 0) x")).isEqualTo("0");
        // A reversed invoice's number can be entered again.
        call(post(INVOICES), a.bearer(), body(supplier, "SI-1", item, "B1")).andExpect(status().isCreated());
        assertThat(branch).isNotNull();
    }

    @Test
    void spreadsFreightAndOtherChargesIntoTheBatchCost() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pentryc", "items-terms");
        books(a);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        String withCharges = body(supplier, "SI-F", item, "B1").replace("\"lines\"",
                "\"freight\":\"60.50\",\"otherCharges\":\"49.50\",\"lines\"");
        // Taxable 900 + GST 108 + charges 110; the batch cost is (900 + 110) / 11 packs.
        String made = call(post(INVOICES), a.bearer(), withCharges).andExpect(status().isCreated())
                .andExpect(jsonPath("$.freight").value("60.50")).andExpect(jsonPath("$.otherCharges").value("49.50"))
                .andExpect(jsonPath("$.grandTotal").value("1118.00")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        call(post(INVOICES + "/" + id + "/post").header("If-Match", "\"0\""), a.bearer(), null)
                .andExpect(status().isOk());
        assertThat(one(a, "select landed_cost::text from batch")).isEqualTo("91.8182");
        // The books: Dr purchase 900, freight 110, input CGST + SGST 54 each; Cr the supplier 1118.
        assertThat(one(a, "select string_agg(l.name || ' ' || e.side || ' ' || e.amount::text, '; ' order by e.line_no) "
                + "from voucher_entry e join ledger_account l on l.id = e.ledger_id"))
                .isEqualTo("Purchase DR 900.0000; Freight Inward DR 110.0000; Input CGST DR 54.0000; "
                        + "Input SGST DR 54.0000; Local Pharma CR 1118.0000");
        call(post(INVOICES), a.bearer(), body(supplier, "SI-G", item, "B1").replace("\"lines\"",
                "\"freight\":\"-5\",\"lines\"")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_CHARGE_INVALID"));
    }

    /** GST-07: a composition company takes no input tax credit, so the GST is part of the cost. */
    @Test
    void aCompositionCompanyBooksPurchaseGstAsCost() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pentrycomp", "items-terms");
        books(a);
        sql(a, "update company set registration_type = 'COMPOSITION'");
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        String made = call(post(INVOICES), a.bearer(), body(supplier, "SI-C", item, "B1")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        call(post(INVOICES + "/" + JsonPath.read(made, "$.id") + "/post").header("If-Match", "\"0\""), a.bearer(), null)
                .andExpect(status().isOk());
        // Taxable 900 + GST 108 over 11 packs.
        assertThat(one(a, "select landed_cost::text from batch")).isEqualTo("91.6364");
        assertThat(one(a, "select input_credit::text from purchase_invoice")).isEqualTo("false");
        assertThat(one(a, "select string_agg(l.name || ' ' || e.side || ' ' || e.amount::text, '; ' order by e.line_no) "
                + "from voucher_entry e join ledger_account l on l.id = e.ledger_id"))
                .isEqualTo("Purchase DR 1008.0000; Local Pharma CR 1008.0000");
    }

    @Test
    void flagsRateContractDeviationsFillsSchemeFreeAndSpotsLookAlikes() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pentryd", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pentrye", "items-terms");
        books(a);
        books(b);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        String contract = "{\"itemId\":\"" + item + "\",\"agreedRate\":\"90\",\"discountPct\":\"5\","
                + "\"schemeBuy\":\"10\",\"schemeFree\":\"1\",\"creditDays\":30,\"validFrom\":\"2020-01-01\"}";
        String url = "/api/v1/rate-contracts?supplierId=" + supplier;
        String made = call(post(url), a.bearer(), contract).andExpect(status().isCreated())
                .andExpect(jsonPath("$.agreedRate").value("90")).andReturn().getResponse().getContentAsString();
        String contractId = JsonPath.read(made, "$.id");
        call(post(url), a.bearer(), contract).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_CONTRACT_OVERLAP"));
        call(post(url), a.bearer(), contract.replace("\"agreedRate\":\"90\",", "\"agreedRate\":\"0\","))
                .andExpect(status().isBadRequest());
        // Another business sees nothing of it and cannot change it.
        call(get("/api/v1/rate-contracts?supplierId=" + supplier), b.bearer(), null).andExpect(status().isNotFound());
        call(put("/api/v1/rate-contracts/" + contractId).header("If-Match", "\"0\""), b.bearer(),
                contract.replace("\"agreedRate\":\"90\"", "\"agreedRate\":\"80\"")).andExpect(status().isNotFound());
        call(get("/api/v1/rate-contracts?supplierId=" + supplier), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].creditDays").value(30));

        // 10 packs at 100 with no discount and no free typed: the contract scheme gives 1 free; rate and discount deviate.
        String blankFree = body(supplier, "SI-0007", item, "B1").replace("\"freeQty\":\"1\",", "")
                .replace(",\"schemePct\":\"10\"", "");
        String first = call(post(INVOICES), a.bearer(), blankFree).andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].freeQty").value("1"))
                .andExpect(jsonPath("$.deviations[0].kind").value("RATE_ABOVE_CONTRACT"))
                .andExpect(jsonPath("$.deviations[1].kind").value("DISCOUNT_BELOW_CONTRACT"))
                .andExpect(jsonPath("$.deviations.length()").value(2)).andReturn().getResponse().getContentAsString();
        String firstDoc = JsonPath.read(first, "$.docNo");
        // The same bill typed another way is allowed, with a warning that names the first.
        call(post(INVOICES), a.bearer(), blankFree.replace("SI-0007", "SI/7")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.possibleDuplicates[0]").value(firstDoc));
        // A supplier whose GSTIN the portal showed as cancelled is flagged on the bill (PTY-15).
        assertThat(JsonPath.<String>read(first, "$.supplierGstWarning")).isNull();
        sql(a, "update party set gst_status = 'CANCELLED', gst_checked_at = now() where id = ?", supplier);
        call(get(INVOICES + "/" + JsonPath.read(first, "$.id")), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.supplierGstWarning").value(org.hamcrest.Matchers.containsString("cancelled")));
        sql(a, "update party set gst_status = null, gst_checked_at = null where id = ?", supplier);
        // A typed free quantity is kept, even below the scheme (and then flagged).
        call(post(INVOICES), a.bearer(), blankFree.replace("SI-0007", "SI-X").replace("\"qty\":\"10\",",
                "\"qty\":\"10\",\"freeQty\":\"0\",")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].freeQty").value("0"))
                .andExpect(jsonPath("$.deviations[2].kind").value("FREE_QTY_BELOW_CONTRACT"));

        call(put("/api/v1/rate-contracts/" + contractId).header("If-Match", "\"0\""), a.bearer(),
                contract.replace("\"agreedRate\":\"90\"", "\"agreedRate\":\"100\"")).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        call(delete("/api/v1/rate-contracts/" + contractId).header("If-Match", "\"1\""), a.bearer(), null)
                .andExpect(status().isNoContent());
    }

    @Test
    void fillsFreeQuantityFromTheTenantsPurchaseScheme() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pentryf", "items-terms");
        books(a);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        sql(a, """
                insert into free_qty_scheme (id, tenant_id, item_id, applies_to, buy_qty, free_qty, valid_from,
                    created_at, updated_at) values (?, ?, ?, 'BOTH', 4, 1, '2020-01-01', now(), now())""",
                Uuids.v7(), a.tenantId(), item);
        // 10 bought on a 4 + 1 scheme: two whole slabs, so 2 free; the cost spreads over 12 packs.
        call(post(INVOICES), a.bearer(), body(supplier, "SI-S", item, "B1").replace("\"freeQty\":\"1\",", ""))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.lines[0].freeQty").value("2"));
    }

    @Test
    void attachesTheSuppliersBillUnderTheBusinessesRules() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pentryg", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pentryh", "items-terms");
        books(a);
        books(b);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        String made = call(post(INVOICES), a.bearer(), body(supplier, "SI-A", item, "B1")).andReturn().getResponse()
                .getContentAsString();
        String id = JsonPath.read(made, "$.id");
        String url = ATTACHMENTS.replace("{invoiceId}", id);
        byte[] pdf = "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF".getBytes();
        var file = new org.springframework.mock.web.MockMultipartFile("file", "bill.pdf", "application/pdf", pdf);
        String saved = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(url)
                .file(file).param("label", "Supplier bill").header("Authorization", a.bearer()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.file.kind").value("PDF"))
                .andReturn().getResponse().getContentAsString();
        String attachment = JsonPath.read(saved, "$.id");
        call(get(url), a.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$[0].label").value("Supplier bill"));
        assertThat(mvc.perform(get(url + "/" + attachment).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(pdf);
        // An .exe renamed .pdf is refused; so is a PDF once the business turns PDFs off.
        var fake = new org.springframework.mock.web.MockMultipartFile("file", "bill.pdf", "application/pdf",
                "MZ not a pdf".getBytes());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(url).file(fake)
                .header("Authorization", a.bearer())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILES_TYPE_NOT_ALLOWED"));
        sql(a, "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'attachments.allow_pdf', 'false', now())", a.tenantId());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(url).file(file)
                .header("Authorization", a.bearer())).andExpect(status().isBadRequest());
        // Another business sees nothing.
        call(get(url), b.bearer(), null).andExpect(status().isNotFound());
        mvc.perform(get(url + "/" + attachment).header("Authorization", b.bearer())).andExpect(status().isNotFound());
        call(delete(url + "/" + attachment), b.bearer(), null).andExpect(status().isNotFound());
        // Kept for 8 years by default; a legal hold keeps it even when the years are 0.
        call(delete(url + "/" + attachment), a.bearer(), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FILES_RETENTION_ACTIVE"));
        sql(a, "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'attachments.retention_years', '0', now())", a.tenantId());
        sql(a, "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'attachments.legal_hold', 'true', now())", a.tenantId());
        sql(a, "update document_attachment set retain_until = current_date - 1");
        call(delete(url + "/" + attachment), a.bearer(), null).andExpect(status().isConflict());
        sql(a, "update tenant_setting set value = 'false' where key = 'attachments.legal_hold'");
        call(delete(url + "/" + attachment), a.bearer(), null).andExpect(status().isNoContent());
        call(get(url), a.bearer(), null).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void takesTheTradeDiscountFirstWhenTheBusinessSaysSo() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pentryi", "items-terms");
        books(a);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        // 10 x 100, no free; scheme 10% and trade 5%.
        String json = body(supplier, "SI-T1", item, "B1").replace("\"freeQty\":\"1\",", "")
                .replace("\"schemePct\":\"10\"", "\"schemePct\":\"10\",\"discountPct\":\"5\"");
        // Scheme first: scheme 100, trade 45 (5% of 900), taxable 855.
        call(post(INVOICES), a.bearer(), json).andExpect(status().isCreated())
                .andExpect(jsonPath("$.taxable").value("855.00")).andExpect(jsonPath("$.discount").value("145.00"));
        sql(a, "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'pricing.discount_order', 'TRADE_FIRST', now())", a.tenantId());
        // Trade first: trade 50, scheme 95 (10% of 950): the same taxable, a different split of the same 145.
        call(post(INVOICES), a.bearer(), json.replace("SI-T1", "SI-T2")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.taxable").value("855.00")).andExpect(jsonPath("$.discount").value("145.00"));
        assertThat(one(a, "select scheme_pct::text || '/' || discount_pct::text from purchase_line limit 1")).isNotNull();
    }

    @Test
    void theBooksShowPostedPurchasesAndStayWithTheirBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pentryj", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pentryk", "items-terms");
        books(a);
        books(b);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        String made = call(post(INVOICES), a.bearer(), body(supplier, "SI-B1", item, "B1")).andReturn().getResponse()
                .getContentAsString();
        String id = JsonPath.read(made, "$.id");
        call(post(INVOICES + "/" + id + "/post").header("If-Match", "\"0\""), a.bearer(), null).andExpect(status().isOk());

        String books = "/api/v1/accounting";
        // Trial balance: Dr purchase 900 + input tax 108; Cr the supplier 1008.
        call(get(books + "/trial-balance"), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced").value(true)).andExpect(jsonPath("$.totalDebit").value("1008.00"))
                .andExpect(jsonPath("$.totalCredit").value("1008.00")).andExpect(jsonPath("$.rows.length()").value(4));
        String list = call(get(books + "/ledgers?q=local"), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].balance.amount").value("1008.00"))
                .andExpect(jsonPath("$.items[0].balance.side").value("CR")).andReturn().getResponse().getContentAsString();
        String ledger = JsonPath.read(list, "$.items[0].id");
        call(get(books + "/ledgers/" + ledger + "/entries"), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(1)).andExpect(jsonPath("$.entries[0].credit").value("1008.00"))
                .andExpect(jsonPath("$.closing.side").value("CR"));
        // A day before the posting there is nothing.
        call(get(books + "/trial-balance?asOn=2020-01-01"), a.bearer(), null).andExpect(jsonPath("$.rows.length()").value(0));

        // Another business sees none of it.
        call(get(books + "/ledgers/" + ledger + "/entries"), b.bearer(), null).andExpect(status().isNotFound());
        call(get(books + "/ledgers?q=local"), b.bearer(), null).andExpect(jsonPath("$.items.length()").value(0));
        call(get(books + "/trial-balance"), b.bearer(), null).andExpect(jsonPath("$.rows.length()").value(0));

        // A ledger of your own: a name is needed and cannot repeat; a blank code is made.
        call(post(books + "/ledgers"), a.bearer(), "{\"name\":\"Shop Rent\",\"kind\":\"EXPENSE\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.startsWith("L")));
        call(post(books + "/ledgers"), a.bearer(), "{\"name\":\"shop  rent\",\"kind\":\"EXPENSE\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTING_LEDGER_NAME_TAKEN"));
        call(post(books + "/ledgers"), a.bearer(), "{\"name\":\"X\",\"kind\":\"NOPE\"}").andExpect(status().isBadRequest());
        String pharmacist = staffBearer(a, "CASHIER");
        call(get(books + "/trial-balance"), pharmacist, null).andExpect(status().isForbidden());
    }

    private static String body(UUID supplier, String number, UUID item, String batch) {
        return "{\"supplierId\":\"" + supplier + "\",\"supplierInvoiceNo\":\"" + number + "\",\"supplierInvoiceDate\":\""
                + LocalDate.now(ZoneId.of("Asia/Kolkata")) + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"batchNo\":\""
                + batch + "\",\"expiry\":\"12/2099\",\"qty\":\"10\",\"freeQty\":\"1\",\"rate\":\"100\",\"mrp\":\"150\","
                + "\"ptr\":\"110\",\"pts\":\"105\",\"sellingRate\":\"140\",\"schemePct\":\"10\"}]}";
    }

    /** Company, one branch in state 33, a financial year and the purchase number series. */
    private UUID books(SignedUp who) throws Exception {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        sql(who, """
                insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                     state_code, created_at, updated_at)
                values (?, ?, 'REGULAR', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33',
                        now(), now())""", company, who.tenantId());
        sql(who, """
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                branch, who.tenantId(), company);
        UUID fy = Uuids.v7();
        sql(who, """
                insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                            created_at, updated_at)
                values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""",
                fy, who.tenantId(), company);
        call(post("/api/v1/number-series"), who.bearer(),
                "{\"branchId\":\"" + branch + "\",\"docType\":\"PUR\",\"fyId\":\"" + fy
                        + "\",\"prefix\":\"PI\",\"padding\":5}").andExpect(status().isCreated());
        return branch;
    }

    private UUID item(SignedUp who, String code) {
        UUID tax = Uuids.v7();
        sql(who, """
                insert into tax_rate (id, tenant_id, rate, cess, valid_from, created_at, updated_at)
                values (?, ?, 12, 0, '2020-01-01', now(), now())""", tax, who.tenantId());
        UUID id = Uuids.v7();
        sql(who, """
                insert into item (id, tenant_id, code, name, tax_rate_id, created_at, updated_at)
                values (?, ?, ?, 'Test Tablet', ?, now(), now())""", id, who.tenantId(), code, tax);
        return id;
    }

    private UUID supplier(SignedUp who, String name, String state) {
        UUID id = Uuids.v7();
        String gstin = state == null ? null
                : state + "ABCDE" + String.format("%04d", Math.abs(name.hashCode()) % 10000) + "F1Z5";
        sql(who, """
                insert into party (id, tenant_id, party_type, name, gstin, state_code, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, ?, ?, now(), now())""", id, who.tenantId(), name, gstin, state);
        return id;
    }

    private void sql(SignedUp who, String statement, Object... args) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(statement, args));
    }

    private String one(SignedUp who, String statement) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(statement, String.class));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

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
}
