package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.FakeGsp;
import com.setupsworks.marunthagam.modules.sales.api.DashboardCount;
import com.setupsworks.marunthagam.modules.sales.api.WholesaleOrderCounts;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
 * The wholesale invoice page (/api/v1/wholesale/invoices, WHS-06 / WHS-15 / WHS-16 / DOC-06) on PostgreSQL 17: additional charges with GST and their ledger, the combined distributor bill,
 * dispatch details, the e-invoice (off by default, the test provider), permissions and another tenant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.gsp.allow-insecure=true",
        "meno.security.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.security.vault.key-id=test"
})
@AutoConfigureMockMvc
class WholesaleInvoiceIntegrationTest {

    private static final String BASE = "/api/v1/sales-orders";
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
    Clock clock;

    @Autowired
    WholesaleOrderCounts counts;

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }



    private record Stock(UUID branch, UUID fy, UUID pharmacist, UUID customer, UUID amox, UUID cetri, UUID amoxBatch, UUID cetriBatch) {
    }

    /** Series, a customer, two medicines with a batch each (amox 6 in stock, PTR 100, MRP 140; cetri 50, PTR 40, MRP 60), a pharmacist and the A4 template. */
    private Stock shop(SignedUp o) throws Exception {
        Books b = books(o);
        series(o, b.branch(), b.fy(), "SO", "SO");
        series(o, b.branch(), b.fy(), "INV", "INV");
        UUID customer = party(o, "RETAILER", "Gamma Medicals", true);
        UUID amox = item(o, "Amoxicillin 250", true);
        UUID cetri = item(o, "Cetirizine 10", true);
        UUID amoxBatch = Uuids.v7();
        UUID cetriBatch = Uuids.v7();
        UUID pharmacist = Uuids.v7();
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            for (Object[] r : new Object[][] { { amoxBatch, amox, "AMX-1", "100", 6, "140" }, { cetriBatch, cetri, "CET-1", "40", 50, "60" } }) {
                jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, ptr, mrp, status, created_at, updated_at) values (?, ?, ?, ?, ?, current_date + 365, ?::numeric, ?::numeric, 'ACTIVE', now(), now())",
                        r[0], o.tenantId(), b.branch(), r[1], r[2], r[3], r[5]);
                jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, ?, now(), now())", r[0], o.tenantId(), b.branch(), r[4]);
            }
            jdbc.update("insert into pharmacist (id, tenant_id, name, reg_no, council_state, is_active, created_at, updated_at) values (?, ?, 'Test Pharmacist', 'REG-1', '33', true, now(), now())", pharmacist, o.tenantId());
            jdbc.update("insert into sales_print_template (id, tenant_id, code, name, paper_size, active, created_at, updated_at) values (?, ?, 'A4', 'A4', 'A4', true, now(), now()) on conflict do nothing", Uuids.v7(), o.tenantId());
            return null;
        });
        return new Stock(b.branch(), b.fy(), pharmacist, customer, amox, cetri, amoxBatch, cetriBatch);
    }


    private static final String WH = "/api/v1/wholesale/invoices";
    private static final String INV = "/api/v1/sales/invoices";

    private void setting(SignedUp o, String key, String value) {
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, ?, ?, now()) on conflict (tenant_id, key) do update set value = excluded.value", o.tenantId(), key, value));
    }

    private String invoiceBody(Stock s, String extra) {
        return ("{\"branchId\":\"%s\",\"pharmacistId\":\"%s\",\"saleType\":\"WHOLESALE\",\"printTemplate\":\"A4\",\"compositionScheme\":false,\"partyId\":\"%s\",\"lines\":[{\"itemId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"5\",\"discountPct\":\"0\","
                + "\"cashDiscountPct\":\"0\",\"specialDiscountPct\":\"0\"},{\"itemId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"1\",\"discountPct\":\"0\",\"cashDiscountPct\":\"0\",\"specialDiscountPct\":\"0\",\"replacement\":true}]%s}")
                .formatted(s.branch(), s.pharmacist(), s.customer(), s.amox(), s.amoxBatch(), s.amox(), s.amoxBatch(), extra);
    }

    private void gst(SignedUp o, Stock s) {
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            UUID rate = Uuids.v7();
            jdbc.update("insert into tax_rate (id, tenant_id, rate, cess, valid_from, created_at, updated_at) values (?, ?, 12, 0, current_date - 400, now(), now())", rate, o.tenantId());
            jdbc.update("insert into hsn_tax (id, tenant_id, hsn, tax_rate_id, valid_from, created_at, updated_at) values (?, ?, '3004', ?, current_date - 400, now(), now())", Uuids.v7(), o.tenantId(), rate);
            jdbc.update("update item set hsn_code = '3004' where id = ?", s.amox());
            return null;
        });
    }

    private String postedInvoice(SignedUp o, Stock s, String extra) throws Exception {
        String created = call(post(INV).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(invoiceBody(s, extra)), o).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        call(post(INV + "/" + id + "/post").header("If-Match", "\"0\""), o).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1)); // what the paper keeps is no second change
        return id;
    }

    @SuppressWarnings("unchecked")
    /** INT-01: the business's own GSP account makes the IRN, and a refused call leaves the reason on the connection. */
    @Test
    void theEInvoiceGoesThroughTheBusinesssOwnProvider() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-gsp", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "wh-gsp-b", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("update party set gstin = '33ABCDE1234F1Z5' where id = ?", s.customer());
            jdbc.update("update company set registration_type = 'REGULAR', gstin = '33ABCDE1234F1Z7' where tenant_id = ?", o.tenantId());
            jdbc.update("insert into party_address (id, tenant_id, party_id, address_type, line1, pincode, state_code, city, created_at, updated_at) values (?, ?, ?, 'BILLING', '5 Market Road', '600002', '33', 'Chennai', now(), now())",
                    Uuids.v7(), o.tenantId(), s.customer());
            return null;
        });
        String id = postedInvoice(o, s, "");
        setting(o, "einvoice.enabled", "true");
        setting(o, "einvoice.provider", "GSP");
        setting(o, "einvoice.turnover_crore", "12");
        call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("GSP_NOT_CONNECTED"));
        try (FakeGsp gsp = new FakeGsp()) {
            String connection = "{\"einvoiceUrl\":\"%s\",\"authHeader\":\"X-Api-Key\",\"key\":\"test-gsp-key\"}".formatted(gsp.url("/einvoice"));
            call(put("/api/v1/gst-provider").contentType(JSON).content(connection), o).andExpect(status().isOk()).andExpect(jsonPath("$.connected").value(true));
            call(put("/api/v1/gst-provider").contentType(JSON).content("{\"einvoiceUrl\":\"%s\",\"authHeader\":\"X-Api-Key\"}".formatted(gsp.url("/elsewhere"))), o)
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("GSP_KEY_NEEDED"));
            get(other.bearer(), "/api/v1/gst-provider").andExpect(jsonPath("$.connected").value(false));
            gsp.answer(401, "{\"message\":\"bad key\"}");
            call(post("/api/v1/gst-provider/test"), o).andExpect(status().isOk()).andExpect(jsonPath("$.lastError").value("The provider refused the key (401)."));
            gsp.answer(400, "{\"message\":\"Duplicate IRN\"}");
            call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("GSP_PROVIDER_ERROR"));
            get(o.bearer(), "/api/v1/gst-provider").andExpect(jsonPath("$.lastError").value("The provider answered 400: Duplicate IRN"));
            gsp.answer(200, "{\"data\":{\"Irn\":\"%s\",\"AckNo\":\"112010000000001\",\"AckDt\":\"2026-12-23 10:15:00\",\"SignedQRCode\":\"signed-qr\"}}".formatted("a".repeat(64)));
            call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isOk()).andExpect(jsonPath("$.issuedBy").value("GSP")).andExpect(jsonPath("$.irn").value("a".repeat(64)));
            assertThat(gsp.keys).containsOnly("test-gsp-key");
            assertThat(gsp.bodies.getLast()).contains("33ABCDE1234F1Z7");
            get(o.bearer(), "/api/v1/gst-provider").andExpect(jsonPath("$.lastError").doesNotExist()).andExpect(jsonPath("$.lastOkAt").isNotEmpty());

            // More headers: sealed, never shown, kept when their value is left out, and sent on every call.
            String more = "{\"einvoiceUrl\":\"%s\",\"cancelUrl\":\"%s\",\"authHeader\":\"X-Api-Key\",\"key\":\"test-gsp-key\",\"extraHeaders\":[%s]}";
            String urls = more.formatted(gsp.url("/einvoice"), gsp.url("/cancel"), "%s");
            call(put("/api/v1/gst-provider").contentType(JSON).content(urls.formatted("{\"name\":\"gstin\"}")), o).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("GSP_HEADER_INVALID"));
            call(put("/api/v1/gst-provider").contentType(JSON).content(urls.formatted("{\"name\":\"Host\",\"value\":\"x\"}")), o).andExpect(status().isUnprocessableEntity());
            call(put("/api/v1/gst-provider").contentType(JSON).content(urls.formatted("{\"name\":\"x-api-key\",\"value\":\"x\"}")), o).andExpect(status().isUnprocessableEntity());
            call(put("/api/v1/gst-provider").contentType(JSON).content(urls.formatted("{\"name\":\"bad name\",\"value\":\"x\"}")), o).andExpect(status().isBadRequest());
            call(put("/api/v1/gst-provider").contentType(JSON).content(urls.formatted("{\"name\":\"gstin\",\"value\":\"33ABCDE1234F1Z7\"},{\"name\":\"x-product\",\"value\":\"EInvoice\"}")), o)
                    .andExpect(status().isOk()).andExpect(jsonPath("$.extraHeaders[1]").value("x-product")).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("33ABCDE1234F1Z7"))));
            call(put("/api/v1/gst-provider").contentType(JSON).content(urls.replace("\"key\":\"test-gsp-key\",", "").formatted("{\"name\":\"gstin\"},{\"name\":\"x-product\",\"value\":\"Changed\"}")), o).andExpect(status().isOk());

            String cancel = WH + "/" + id + "/einvoice/cancel";
            String body = "{\"reason\":\"DATA_ENTRY\",\"remark\":\"Wrong address\"}";
            call(post(cancel).contentType(JSON).content(body), other).andExpect(status().isNotFound());
            call(post(cancel).contentType(JSON).content(body.replace("DATA_ENTRY", "NOPE")), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EINVOICE_CANCEL_REASON_INVALID"));
            call(post(cancel).contentType(JSON).content(body.replace("Wrong address", " ")), o).andExpect(status().isBadRequest());
            // The acknowledgement above is long past, so the window is shut; a fresh one opens it.
            TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update sales_invoice set einvoice_ack_at = now() - interval '25 hours' where id = ?::uuid", id));
            call(post(cancel).contentType(JSON).content(body), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EINVOICE_CANCEL_TOO_LATE"));
            TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update sales_invoice set einvoice_ack_at = now() where id = ?::uuid", id));
            get(o.bearer(), WH + "/" + id).andExpect(jsonPath("$.einvoice.canCancel").value(true)).andExpect(jsonPath("$.einvoice.cancelReasons.length()").value(4));
            // ClearTax's shape of a refusal, answered as 200.
            gsp.answer(200, "{\"Success\":\"N\",\"ErrorDetails\":[{\"error_code\":\"9999\",\"error_message\":\"Active e-way bill\"}]}");
            call(post(cancel).contentType(JSON).content(body), o).andExpect(status().isBadGateway());
            get(o.bearer(), "/api/v1/gst-provider").andExpect(jsonPath("$.lastError").value("The provider refused it: Active e-way bill"));
            // The portal's own shape: the answer as text inside Data.
            gsp.answer(200, "{\"Status\":1,\"Data\":\"{\\\"Irn\\\":\\\"%s\\\",\\\"CancelDate\\\":\\\"2026-12-23 11:15:00\\\"}\"}".formatted("a".repeat(64)));
            call(post(cancel).contentType(JSON).content(body), o).andExpect(status().isOk()).andExpect(jsonPath("$.cancelledAt").value("2026-12-23T05:45:00Z"))
                    .andExpect(jsonPath("$.canCancel").value(false)).andExpect(jsonPath("$.canGenerate").value(false)).andExpect(jsonPath("$.irn").value("a".repeat(64)));
            assertThat(gsp.bodies.getLast()).contains("\"CnlRsn\":\"2\"");
            assertThat(gsp.headers.getLast().get("Gstin")).containsExactly("33ABCDE1234F1Z7");
            assertThat(gsp.headers.getLast().get("X-product")).containsExactly("Changed");
            call(post(cancel).contentType(JSON).content(body), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EINVOICE_CANCELLED"));
            call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EINVOICE_CANCELLED"));
            get(o.bearer(), "/api/v1/gst/e-invoices?status=CANCELLED").andExpect(jsonPath("$.items[0].status").value("CANCELLED")).andExpect(jsonPath("$.summary.cancelled").value(1)).andExpect(jsonPath("$.summary.made").value(0));
        }
    }

    private static final String FREE_LINE = "{\"branchId\":\"%s\",\"pharmacistId\":\"%s\",\"saleType\":\"WHOLESALE\",\"printTemplate\":\"A4\",\"compositionScheme\":false,\"partyId\":\"%s\","
            + "\"lines\":[{\"itemId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"%s\",\"freeQty\":\"%s\",\"discountPct\":\"0\",\"cashDiscountPct\":\"0\",\"specialDiscountPct\":\"0\"}]%s}";

    private String freeBody(Stock s, String qty, String free, String extra) {
        return FREE_LINE.formatted(s.branch(), s.pharmacist(), s.customer(), s.amox(), s.amoxBatch(), qty, free, extra);
    }

    /** Free goods cost nothing but leave the stock, and the sums while typing are the sums that are posted. */
    @Test
    void freeGoodsLeaveTheStockAtNoCharge() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-free", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "wh-free-b", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        String quote = "{\"branchId\":\"%s\",\"partyId\":\"%s\",\"saleType\":\"WHOLESALE\",\"lines\":[{\"itemId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"5\",\"freeQty\":\"1\"}]}"
                .formatted(s.branch(), s.customer(), s.amox(), s.amoxBatch());
        call(post(INV + "/quote").contentType(JSON).content(quote), other).andExpect(status().isBadRequest());
        call(post(INV + "/quote").contentType(JSON).content(quote), o).andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.taxable").value("500.00")).andExpect(jsonPath("$.net").value("560.00")).andExpect(jsonPath("$.taxes.length()").value(1));

        // 6 in stock: 6 billed and 1 free are more than there is.
        call(post(INV).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(freeBody(s, "6", "1", "")), o)
                .andExpect(jsonPath("$.code").value("INVENTORY_INSUFFICIENT_STOCK"));
        String id = draft(o, freeBody(s, "5", "1", ""));
        call(post(INV + "/" + id + "/post").header("If-Match", "\"0\""), o).andExpect(status().isOk());
        assertThat(column(o, id, "grand_total")).isEqualByComparingTo("560");
        assertThat(column(o, id, "(select sum(qty) from sales_line l where l.invoice_id = sales_invoice.id)")).isEqualByComparingTo("6");
        assertThat(column(o, id, "(select qty from stock_balance b where b.batch_id = '" + s.amoxBatch() + "')")).isEqualByComparingTo("0");
    }

    /** A draft has no number until it is posted; saving it again replaces it, and another business never sees it. */
    @Test
    void aDraftIsOpenedChangedThrownAwayAndNumberedOnlyWhenPosted() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-draft", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "wh-draft-b", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        String first = draft(o, freeBody(s, "3", "1", ",\"dispatch\":{\"orderNo\":\"PO-7\",\"cases\":2}"));
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(INV).param("status", "DRAFT"), o).andExpect(jsonPath("$.items[0].id").value(first)).andExpect(jsonPath("$.items[0].docNo").doesNotExist());
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(INV), o).andExpect(jsonPath("$.items.length()").value(0));
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(INV + "/drafts/" + first), other).andExpect(status().isNotFound());
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(INV + "/drafts/" + first), other).andExpect(status().isConflict());
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(INV + "/drafts/" + first), o).andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].qty").value("3")).andExpect(jsonPath("$.lines[0].freeQty").value("1")).andExpect(jsonPath("$.dispatch.orderNo").value("PO-7"));

        String second = draft(o, freeBody(s, "2", "", ",\"replacesDraftId\":\"" + first + "\""));
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(INV + "/drafts/" + first), o).andExpect(status().isNotFound());
        call(post(INV).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(freeBody(s, "2", "", ",\"replacesDraftId\":\"" + first + "\"")), o)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_DRAFT_GONE"));
        String dropped = draft(o, freeBody(s, "1", "", ""));
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(INV + "/drafts/" + dropped), o).andExpect(status().isNoContent());
        call(post(INV + "/" + second + "/post").header("If-Match", "\"0\""), o).andExpect(status().isOk());
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(INV), o).andExpect(jsonPath("$.items[0].docNo").value(org.hamcrest.Matchers.endsWith("1")));
    }

    private java.math.BigDecimal column(SignedUp o, String invoiceId, String column) {
        return TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select " + column + " from sales_invoice where id = ?::uuid", java.math.BigDecimal.class, invoiceId));
    }

    private String draft(SignedUp o, String body) throws Exception {
        String created = call(post(INV).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(body), o).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    /** PRC-02 / DPCO: a retailer pays the trade rate plus GST; a patient never pays more than the MRP, which already holds the GST. */
    @Test
    void wholesaleBillsTheTradeRateAndRetailTheMrpWithItsTaxInside() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-price", "items-terms");
        Stock s = shop(o);

        // No GST rate for the medicine: refused, never billed at 0%.
        call(post(INV).contentType(JSON).content(invoiceBody(s, "")), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_TAX_RATE_MISSING"));
        gst(o, s);

        // Wholesale, 6 x PTR 100 + 12%: 672. TDS is held back by the buyer when paying, so it never raises the invoice.
        call(post(INV).contentType(JSON).content(invoiceBody(s, ",\"tdsPct\":\"1\",\"tdsAmount\":\"6\"")), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_TCS_TDS_DISABLED"));
        setting(o, "taxation.tcs_tds.enabled", "true");
        String wholesale = draft(o, invoiceBody(s, ",\"tdsPct\":\"1\",\"tdsAmount\":\"6\""));
        assertThat(column(o, wholesale, "taxable_total")).isEqualByComparingTo("600");
        assertThat(column(o, wholesale, "grand_total")).isEqualByComparingTo("672");
        assertThat(column(o, wholesale, "tds_amount")).isEqualByComparingTo("6");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select hsn_code from sales_line where invoice_id = ?::uuid and line_no = 1", String.class, wholesale))).isEqualTo("3004");

        // Retail, 6 x MRP 140 = 840 with the GST inside: 750 + 90.
        String retail = draft(o, invoiceBody(s, "").replace("WHOLESALE", "RETAIL"));
        assertThat(column(o, retail, "grand_total")).isEqualByComparingTo("840");
        assertThat(column(o, retail, "taxable_total")).isEqualByComparingTo("750");

        // A trade rate that passes the MRP once GST is added is a wrong rate.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update batch set ptr = 130 where id = ?", s.amoxBatch()));
        call(post(INV).contentType(JSON).content(invoiceBody(s, "")), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_ABOVE_MRP"));

        // Composition: off until switched on, then a bill of supply with no GST.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update batch set ptr = 100 where id = ?", s.amoxBatch()));
        String supply = invoiceBody(s, "").replace("\"compositionScheme\":false", "\"compositionScheme\":true");
        call(post(INV).contentType(JSON).content(supply), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_COMPOSITION_DISABLED"));
        setting(o, "taxation.composition.enabled", "true");
        assertThat(column(o, draft(o, supply), "grand_total")).isEqualByComparingTo("600");

        // The firm's own registration decides without anyone ticking a box, and nothing is left for a return to tax.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update company set registration_type = 'UNREGISTERED'"));
        String untaxed = draft(o, invoiceBody(s, ""));
        assertThat(column(o, untaxed, "grand_total")).isEqualByComparingTo("600");
        java.math.BigDecimal kept = TenantContext.callAs(o.tenantId(), o.userId(),
                () -> jdbc.queryForObject("select max(gst_rate) from sales_line where invoice_id = ?::uuid", java.math.BigDecimal.class, untaxed));
        assertThat(kept).isEqualByComparingTo("0");

        // GST-07: a composition bill needs no e-invoice, and a composition firm can't supply another state.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("update company set registration_type = 'COMPOSITION'");
            return jdbc.update("update party set gstin = '33ABCDE1234F1Z5' where id = ?", s.customer());
        });
        String supplied = postedInvoice(o, s, "");
        call(post(WH + "/" + supplied + "/einvoice"), o).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EINVOICE_BILL_OF_SUPPLY"));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update party set gstin = '29ABCDE1234F1Z5' where id = ?", s.customer()));
        call(post(INV).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(invoiceBody(s, "")), o)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_COMPOSITION_INTER_STATE"));
    }

    /** GST-02 / GST-03: freight taxed on the invoice is part of the supply, so the returns must add up to the ledger. */
    @Test
    void chargesReachTheGstReturnAndTheHsnSummary() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-gstr", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        postedInvoice(o, s, ",\"charges\":[{\"kind\":\"FREIGHT\",\"amount\":\"100\"}]");
        String month = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        get(o.bearer(), "/api/v1/gst/returns/gstr3b?period=" + month).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].taxable").value("700.00")).andExpect(jsonPath("$.rows[0].cgst").value("42.00"));
        String day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        get(o.bearer(), "/api/v1/gst/hsn-summary?from=" + day + "&to=" + day).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.taxable").value("700.0000")).andExpect(jsonPath("$.totals.totalTax").value("84.0000"));
    }

    /** DOC-07: the paper is filled from the masters at posting and keeps saying the same when they change later. */
    @Test
    void thePrintedInvoiceKeepsTheBuyerTheSalesmanTheDueDateAndTheDues() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-paper", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        UUID salesman = Uuids.v7();
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("update party set code = '10001', phone = '9000000001', credit_days = 30 where id = ?", s.customer());
            jdbc.update("insert into party_address (id, tenant_id, party_id, address_type, line1, pincode, state_code, city, created_at, updated_at) values (?, ?, ?, 'BILLING', '1 Sample Road', '600002', '33', 'Chennai', now(), now())",
                    Uuids.v7(), o.tenantId(), s.customer());
            for (String form : new String[] { "20", "21" }) {
                jdbc.update("insert into party_licence (id, tenant_id, party_id, kind, form, number, valid_to, created_at, updated_at) values (?, ?, ?, 'DRUG', ?, ?, current_date + 90, now(), now())",
                        Uuids.v7(), o.tenantId(), s.customer(), form, "SAMPLE/DL/" + form);
            }
            jdbc.update("insert into salesman (id, tenant_id, code, name, mobile, created_at, updated_at) values (?, ?, 'S1', 'Sample Agent', '+919000000002', now(), now())", salesman, o.tenantId());
            jdbc.update("insert into customer_sales_setup (tenant_id, party_id, salesman_id, created_at, updated_at) values (?, ?, ?, now(), now())", o.tenantId(), s.customer(), salesman);
            return null;
        });
        String id = postedInvoice(o, s, ",\"charges\":[{\"kind\":\"FREIGHT\",\"amount\":\"100\"},{\"kind\":\"PACKING\",\"amount\":\"50\"}]");
        java.time.LocalDate made = TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select doc_date from sales_invoice where id = ?::uuid", java.time.LocalDate.class, id));

        // The masters change after posting; the paper does not.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("update party set code = 'NEW', phone = '9000000009', credit_days = 5 where id = ?", s.customer());
            jdbc.update("update party_address set line1 = 'Moved away' where party_id = ?", s.customer());
            jdbc.update("update salesman set name = 'Someone Else' where id = ?", salesman);
            return null;
        });
        String paper = get(o.bearer(), INV + "/" + id + "/print").andExpect(status().isOk())
                .andExpect(jsonPath("$.trade.buyerCode").value("10001")).andExpect(jsonPath("$.trade.buyerPhone").value("9000000001"))
                .andExpect(jsonPath("$.trade.buyerAddress").value("1 Sample Road, Chennai")).andExpect(jsonPath("$.trade.buyerPincode").value("600002"))
                .andExpect(jsonPath("$.trade.buyerLicences").value("SAMPLE/DL/20, SAMPLE/DL/21"))
                .andExpect(jsonPath("$.trade.salesAgent").value("Sample Agent")).andExpect(jsonPath("$.trade.salesAgentPhone").value("9000000002"))
                .andExpect(jsonPath("$.trade.dueDate").value(made.plusDays(30).toString()))
                .andExpect(jsonPath("$.trade.outstanding").value("840.00")).andExpect(jsonPath("$.trade.dueBills").value(1))
                .andExpect(jsonPath("$.trade.totalItems").value(2)).andExpect(jsonPath("$.trade.totalQty").value("6"))
                .andExpect(jsonPath("$.trade.freight").value("100.00")).andExpect(jsonPath("$.trade.charges[0].kind").value("PACKING"))
                .andExpect(jsonPath("$.trade.creditNotes").value("0.00")).andExpect(jsonPath("$.trade.payable").value("840.00"))
                .andReturn().getResponse().getContentAsString();
        // The line amounts add up to the sub total, and the GST table (freight and packing included) to the invoice's tax of 90.
        assertThat(((List<String>) JsonPath.<List<String>>read(paper, "$.trade.lines[*].amount")).stream().map(java.math.BigDecimal::new).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add))
                .isEqualByComparingTo(new java.math.BigDecimal(JsonPath.<String>read(paper, "$.invoice.totals.gross")));
        assertThat(new java.math.BigDecimal(JsonPath.<String>read(paper, "$.taxSummary[0].cgst")).add(new java.math.BigDecimal(JsonPath.<String>read(paper, "$.taxSummary[0].sgst")))).isEqualByComparingTo("90");

        SignedUp other = CrossTenantSupport.signUp(mvc, "wh-paperx", "items-terms");
        get(other.bearer(), INV + "/" + id + "/print").andExpect(status().isNotFound());
    }

    @Test
    void additionalChargesTheCombinedBillAndDispatchDetails() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-main", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        get(o.bearer(), WH + "/options").andExpect(status().isOk()).andExpect(jsonPath("$.chargeKinds.length()").value(4)).andExpect(jsonPath("$.chargesGst").value("HIGHEST_LINE_RATE"));

        // Charges are validated: an unknown or repeated kind, a zero amount.
        call(post(INV).contentType(JSON).content(invoiceBody(s, ",\"charges\":[{\"kind\":\"TIPS\",\"amount\":\"5\"}]")), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_CHARGE_KIND_INVALID"));
        call(post(INV).contentType(JSON).content(invoiceBody(s, ",\"charges\":[{\"kind\":\"FREIGHT\",\"amount\":\"0\"}]")), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_CHARGE_AMOUNT_INVALID"));

        // 5 packs + 1 replacement pack at the PTR 100: taxable 600, GST 12% = 72. Freight 100 + packing 50 carry GST at the same 12% (18). Total 600 + 150 + 90 = 840.
        String charges = ",\"charges\":[{\"kind\":\"FREIGHT\",\"amount\":\"100\"},{\"kind\":\"PACKING\",\"amount\":\"50\"}]";
        var r0 = call(post(INV).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(invoiceBody(s, charges)), o).andReturn().getResponse();
        assertThat(r0.getStatus()).as(r0.getContentAsString()).isEqualTo(201);
        String created = r0.getContentAsString();
        String id = JsonPath.read(created, "$.id");
        get(o.bearer(), WH + "/" + id).andExpect(status().isNotFound()); // a draft has no page yet
        call(post(INV + "/" + id + "/post").header("If-Match", "\"0\""), o).andExpect(status().isOk());
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select grand_total from sales_invoice where id = ?::uuid", java.math.BigDecimal.class, id))).isEqualByComparingTo("840");
        // The charges have their own ledger and the voucher balances.
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from ledger_account where system_code = 'INVOICE_CHARGES'", Integer.class))).isEqualTo(1);

        // A posted credit note against the invoice (sales return, 100 + 12 tax).
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, sales_invoice_id, settle_mode, status, taxable_total, cgst_total, sgst_total, igst_total, cess_total, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, 'CN/0001', current_date, ?::uuid, 'REFUND', 'POSTED', 100, 6, 6, 0, 0, 112, now(), now(), now())""", Uuids.v7(), o.tenantId(), s.branch(), s.fy(), id));
        String view = get(o.bearer(), WH + "/" + id).andExpect(status().isOk()).andExpect(jsonPath("$.invoice.status").value("POSTED")).andExpect(jsonPath("$.charges.length()").value(2))
                .andExpect(jsonPath("$.charges[?(@.kind=='FREIGHT')].gstAmount").value("12.00")).andExpect(jsonPath("$.combined.charges").value("150.00")).andExpect(jsonPath("$.combined.chargesGst").value("18.00"))
                .andExpect(jsonPath("$.combined.other").value("0.00")).andExpect(jsonPath("$.combined.netPayable").value("728.00")).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(view, "$.combined.sections[*].section")).containsExactly("SALE", "SALES_RETURN", "BRK_EXP_RETURN", "REPLACEMENT");
        assertThat((List<String>) JsonPath.read(view, "$.combined.sections[*].total")).containsExactly("560.00", "112.00", "0.00", "112.00");
        assertThat((List<String>) JsonPath.read(view, "$.combined.sections[1].documents[*].docNo")).containsExactly("CN/0001");


        // Dispatch: validation, first save, version, correction.
        String put = WH + "/" + id + "/dispatch";
        call(put(put).contentType(JSON).content("{\"vehicleNo\":\"!!\"}"), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_VEHICLE_INVALID"));
        call(put(put).contentType(JSON).content("{\"cases\":0}"), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_DISPATCH_CASES_INVALID"));
        call(put(put).contentType(JSON).content("{\"weightKg\":\"-3\"}"), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_DISPATCH_WEIGHT_INVALID"));
        call(put(put).contentType(JSON).content("{\"orderDate\":\"2020-01-01\"}"), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_DISPATCH_ORDER_NO_INVALID"));
        String saved = call(put(put).contentType(JSON).content("{\"orderNo\":\"PO-77\",\"orderDate\":\"2020-01-01\",\"lrNo\":\"LR-9\",\"transporterName\":\"Fast Cargo\",\"vehicleNo\":\"tn 09 ab 1234\",\"cases\":4,\"weightKg\":\"36.5\"}"), o)
                .andExpect(status().isOk()).andExpect(jsonPath("$.vehicleNo").value("TN 09 AB 1234")).andExpect(jsonPath("$.version").value(0)).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(saved, "$.weightKg")).isEqualTo("36.5");
        call(put(put).contentType(JSON).content("{\"cases\":5}"), o).andExpect(status().isPreconditionRequired());
        call(put(put).contentType(JSON).header("If-Match", "\"9\"").content("{\"cases\":5}"), o).andExpect(status().isConflict());
        call(put(put).contentType(JSON).header("If-Match", "\"0\"").content("{\"orderNo\":\"PO-77\",\"cases\":5}"), o).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        get(o.bearer(), WH + "/" + id).andExpect(jsonPath("$.dispatch.cases").value(5)).andExpect(jsonPath("$.dispatch.orderNo").value("PO-77")).andExpect(jsonPath("$.canDispatch").value(true));
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from audit_log where entity_type = 'SALES_INVOICE' and entity_id = ? and summary like 'Set the dispatch%'", Integer.class, id))).isEqualTo(2);

        // Another business sees nothing; the wrong role can neither look nor change.
        SignedUp other = CrossTenantSupport.signUp(mvc, "wh-other", "items-terms");
        get(other.bearer(), WH + "/" + id).andExpect(status().isNotFound());
        call(put(put).contentType(JSON).content("{\"cases\":1}"), other).andExpect(status().isNotFound());
        String operator = staff(o, "BILLING_OPERATOR", s.branch());
        mvc.perform(put(put).header("Authorization", operator).contentType(JSON).content("{\"cases\":1}")).andExpect(status().isForbidden());
        mvc.perform(post(WH + "/" + id + "/einvoice").header("Authorization", operator)).andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(WH + "/" + id)).andExpect(status().isUnauthorized());
    }

    @Test
    void theEInvoiceIsOffByDefaultAndMakesATestIrnOnceEverythingIsInPlace() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-einv", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        // The customer is registered; the invoice snapshots its GSTIN.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update party set gstin = '33ABCDE1234F1Z5' where id = ?", s.customer()));
        String id = postedInvoice(o, s, "");
        get(o.bearer(), WH + "/" + id).andExpect(jsonPath("$.einvoice.enabled").value(false)).andExpect(jsonPath("$.einvoice.applicable").value(false)).andExpect(jsonPath("$.einvoice.canGenerate").value(false))
                .andExpect(jsonPath("$.einvoice.reason").value("E-invoicing is switched off in Settings."));
        call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EINVOICE_NOT_ENABLED"));
        setting(o, "einvoice.enabled", "true");
        call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EINVOICE_PROVIDER_NOT_SET"));
        setting(o, "einvoice.provider", "TEST");
        setting(o, "einvoice.turnover_crore", "12");
        // Missing data is named: the company has no GSTIN and no address PIN on file, the customer no address.
        call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EINVOICE_DATA_MISSING")).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("the customer's address and PIN")));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("update company set registration_type = 'REGULAR', gstin = '33ABCDE1234F1Z7' where tenant_id = ?", o.tenantId());
            jdbc.update("insert into party_address (id, tenant_id, party_id, address_type, line1, pincode, state_code, city, created_at, updated_at) values (?, ?, ?, 'BILLING', '5 Market Road', '600002', '33', 'Chennai', now(), now())",
                    Uuids.v7(), o.tenantId(), s.customer());
            return null;
        });
        get(o.bearer(), WH + "/" + id).andExpect(jsonPath("$.einvoice.applicable").value(true)).andExpect(jsonPath("$.einvoice.canGenerate").value(true));
        String made = call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isOk()).andExpect(jsonPath("$.issuedBy").value("TEST")).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(made, "$.irn")).matches("[0-9a-f]{64}");
        assertThat((String) JsonPath.read(made, "$.signedQr")).isNotBlank();
        call(post(WH + "/" + id + "/einvoice"), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EINVOICE_ALREADY_MADE"));
        get(o.bearer(), WH + "/" + id).andExpect(jsonPath("$.einvoice.irn").value((String) JsonPath.read(made, "$.irn")));
        // E-invoice management: the list by state, the summary and the bulk call.
        String E = "/api/v1/gst/e-invoices";
        get(o.bearer(), E + "?status=MADE").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].status").value("MADE")).andExpect(jsonPath("$.summary.made").value(1)).andExpect(jsonPath("$.summary.pending").value(0))
                .andExpect(jsonPath("$.summary.enabled").value(true)).andExpect(jsonPath("$.summary.applicable").value(true)).andExpect(jsonPath("$.summary.thresholdCrore").value(5));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update stock_balance set qty = 10 where batch_id = ?", s.amoxBatch()));
        String second = postedInvoice(o, s, "");
        get(o.bearer(), E + "?status=PENDING").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(second)).andExpect(jsonPath("$.summary.pending").value(1));
        get(o.bearer(), E).andExpect(jsonPath("$.totalItems").value(2));
        get(o.bearer(), E + "?status=NOPE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EINVOICE_STATUS_INVALID"));
        get(o.bearer(), E + "?q=a").andExpect(status().isBadRequest());
        get(o.bearer(), E + "?from=2026-12-31&to=2026-01-01").andExpect(status().isBadRequest());
        call(post(E + "/generate").contentType(JSON).content("{\"invoiceIds\":[]}"), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EINVOICE_BULK_SIZE_INVALID"));
        call(post(E + "/generate").contentType(JSON).content("{\"invoiceIds\":[\"%s\",\"%s\"]}".formatted(id, second)), o).andExpect(status().isOk()).andExpect(jsonPath("$.made").value(1)).andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.results[?(@.invoiceId=='%s')].code".formatted(id)).value("EINVOICE_ALREADY_MADE")).andExpect(jsonPath("$.results[?(@.invoiceId=='%s')].ok".formatted(second)).value(true));
        get(o.bearer(), E + "?status=PENDING").andExpect(jsonPath("$.totalItems").value(0));
        String viewer = staff(o, "ACCOUNTANT", s.branch());
        get(viewer, E).andExpect(status().isOk());
        mvc.perform(post(E + "/generate").header("Authorization", viewer).contentType(JSON).content("{\"invoiceIds\":[\"%s\"]}".formatted(second))).andExpect(status().isOk());
        SignedUp other = CrossTenantSupport.signUp(mvc, "wh-einv-other", "items-terms");
        get(other.bearer(), E).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(post(E + "/generate").header("Authorization", staff(o, "BILLING_OPERATOR", s.branch())).contentType(JSON).content("{\"invoiceIds\":[\"%s\"]}".formatted(second))).andExpect(status().isForbidden());
        // A customer without a GSTIN gets none.
        UUID walkIn = party(o, "RETAILER", "Delta Medicals", true);
        String plain = call(post(INV).contentType(JSON).content(invoiceBody(s, "").replace(s.customer().toString(), walkIn.toString()).replace("\"qty\":\"5\"", "\"qty\":\"0.5\"").replace("\"qty\":\"1\"", "\"qty\":\"0.5\"")), o).andReturn().getResponse().getContentAsString();
        assertThat(plain).isNotBlank();
        call(post(WH + "/" + UUID.randomUUID() + "/einvoice"), o).andExpect(status().isNotFound());
    }

    /** PTY-04 / CMP-05: the seller's drug licence is printed on the bill, and a retailer whose drug licence has ended (or is missing) is refused when the tenant turns the check on. */
    @Test
    void theSellersLicenceIsOnTheBillAndAnExpiredRetailerLicenceBlocksTheSaleWhenTheSettingIsOn() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-licence", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        UUID company = TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select company_id from branch where id = ?", UUID.class, s.branch()));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("insert into licence (id, tenant_id, company_id, branch_id, kind, number, valid_to, created_at, updated_at) values (?, ?, ?, null, 'DRUG_RETAIL', 'DL-RETAIL-1', current_date + 300, now(), now())", Uuids.v7(), o.tenantId(), company);
            jdbc.update("insert into licence (id, tenant_id, company_id, branch_id, kind, number, valid_to, created_at, updated_at) values (?, ?, ?, ?, 'DRUG_WHOLESALE', 'DL-WHOLESALE-1', current_date + 300, now(), now())", Uuids.v7(), o.tenantId(), company, s.branch());
            return null;
        });
        String create = INV;

        // Off by default: a retailer with no licence on file still gets a draft, and the bill carries the seller's wholesale licence (the branch's own).
        String first = call(post(create).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(invoiceBody(s, "")), o).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.id");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select seller_dl_no from sales_invoice where id = ?::uuid", String.class, firstId))).isEqualTo("DL-WHOLESALE-1");

        // On: no licence on file, then an expired one, are refused at the draft and at posting; a valid one passes.
        setting(o, "sales.block_expired_retailer_licence", "true");
        call(post(create).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(invoiceBody(s, "")), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_RETAILER_LICENCE_MISSING"));
        call(post(INV + "/" + firstId + "/post").header("If-Match", "\"0\""), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_RETAILER_LICENCE_MISSING"));
        UUID licence = Uuids.v7();
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("insert into party_licence (id, tenant_id, party_id, kind, form, number, valid_to, created_at, updated_at) values (?, ?, ?, 'DRUG', '20', 'DL-BUYER-1', current_date - 1, now(), now())", licence, o.tenantId(), s.customer()));
        call(post(create).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(invoiceBody(s, "")), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_RETAILER_LICENCE_EXPIRED"));
        call(post(INV + "/" + firstId + "/post").header("If-Match", "\"0\""), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_RETAILER_LICENCE_EXPIRED"));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update party_licence set valid_to = current_date + 90 where id = ?", licence));
        call(post(INV + "/" + firstId + "/post").header("If-Match", "\"0\""), o).andExpect(status().isOk());
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from sales_invoice where id = ?::uuid and status = 'POSTED'", Long.class, firstId))).isEqualTo(1);
    }

    /** CAT-12, INV-20: a blocked, recalled or listed batch never leaves on an invoice, not even from a draft made before. */
    @Test
    void anInvoiceNeverSellsABlockedRecalledOrListedBatchNorAnotherMedicinesBatch() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "wh-recall", "items-terms");
        Stock s = shop(o);
        gst(o, s);
        String ready = draft(o, invoiceBody(s, ""));

        // The batch of one medicine on the line of another would take the wrong stock.
        call(post(INV).contentType(JSON).content(invoiceBody(s, "").replace(s.amoxBatch().toString(), s.cetriBatch().toString())), o)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_BATCH_INVALID"));

        batchStatus(o, s.amoxBatch(), "RECALLED");
        call(post(INV).contentType(JSON).content(invoiceBody(s, "")), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_BATCH_BLOCKED"));
        call(post(INV + "/" + ready + "/post").header("If-Match", "\"0\""), o).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVENTORY_BATCH_BLOCKED"));
        batchStatus(o, s.amoxBatch(), "ACTIVE");

        call(post("/api/v1/compliance/banned-drugs").contentType(JSON).content("{\"kind\":\"RECALLED\",\"title\":\"Test recall\",\"itemId\":\"" + s.amox()
                + "\",\"batchNo\":\"amx-1\",\"referenceNo\":\"TEST 1\",\"notifiedOn\":\"2026-01-05\"}"), o).andExpect(status().isCreated());
        call(post(INV).contentType(JSON).content(invoiceBody(s, "")), o).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_ITEM_PROHIBITED"));
        call(post(INV + "/" + ready + "/post").header("If-Match", "\"0\""), o).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVENTORY_ITEM_PROHIBITED"));

        // Every refusal rolled back: still a draft, and all 6 packs on the shelf.
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select status from sales_invoice where id = ?::uuid", String.class, ready))).isEqualTo("DRAFT");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select qty from stock_balance where batch_id = ?", java.math.BigDecimal.class, s.amoxBatch()))).isEqualByComparingTo("6");
    }

    private void batchStatus(SignedUp o, UUID batch, String status) {
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update batch set status = ?, block_reason = case when ? = 'ACTIVE' then null else 'Test block' end where id = ?", status, status, batch));
    }

    private ResultActions get(String bearer, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Authorization", bearer));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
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
            // A two-year span around today so the test does not depend on the date it runs.
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }
    private UUID party(SignedUp who, String type, String name, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?)""", id, who.tenantId(), type, name, active, now, now));
        return id;
    }
    private UUID item(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), name, active));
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
    private String createOrder(SignedUp who, UUID customer, String... lines) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(body(customer, null, null, null, lines)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }
    private static String body(UUID customer, String branch, String expected, String notes, String... lines) {
        StringBuilder sb = new StringBuilder("{\"customerId\":\"").append(customer).append("\",\"source\":\"PHONE\"");
        if (branch != null) {
            sb.append(",\"branchId\":\"").append(branch).append('"');
        }
        if (expected != null) {
            sb.append(",\"expectedDate\":\"").append(expected).append('"');
        }
        if (notes != null) {
            sb.append(",\"notes\":\"").append(notes).append('"');
        }
        return sb.append(",\"lines\":[").append(String.join(",", lines)).append("]}").toString();
    }
    private static String line(UUID item, String qty, String free, String rate, String discount) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\",\"freeQty\":\"%s\",\"rate\":\"%s\",\"discountPct\":\"%s\"}"
                .formatted(item, qty, free, rate, discount);
    }
    private String series(SignedUp owner, UUID branch, UUID fy, String docType, String prefix) throws Exception {
        String res = call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}"
                        .formatted(branch, docType, fy, prefix)), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }
}
