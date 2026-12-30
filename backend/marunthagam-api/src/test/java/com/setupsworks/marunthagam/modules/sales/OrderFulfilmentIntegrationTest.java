package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
 * Pending orders, pick list and invoice from an order (WHS-02) on PostgreSQL 17: what is pending, the pick list with its shortfall, partial
 * invoices that post and leave a backorder, free quantity, limits, reservation, audit, permissions and another tenant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class OrderFulfilmentIntegrationTest {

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

    /** Series, a customer, two medicines with a batch each (amox 6 in stock, MRP 100; cetri 50, MRP 40), a pharmacist and the A4 template. */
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
            for (Object[] r : new Object[][] { { amoxBatch, amox, "AMX-1", "100", 6 }, { cetriBatch, cetri, "CET-1", "40", 50 } }) {
                jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status, created_at, updated_at) values (?, ?, ?, ?, ?, current_date + 365, ?::numeric, 'ACTIVE', now(), now())",
                        r[0], o.tenantId(), b.branch(), r[1], r[2], r[3]);
                jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, ?, now(), now())", r[0], o.tenantId(), b.branch(), r[4]);
            }
            UUID rate = Uuids.v7();
            jdbc.update("insert into tax_rate (id, tenant_id, rate, cess, valid_from, created_at, updated_at) values (?, ?, 12, 0, current_date - 400, now(), now())", rate, o.tenantId());
            jdbc.update("insert into hsn_tax (id, tenant_id, hsn, tax_rate_id, valid_from, created_at, updated_at) values (?, ?, '3004', ?, current_date - 400, now(), now())", Uuids.v7(), o.tenantId(), rate);
            jdbc.update("update item set hsn_code = '3004' where id in (?, ?)", amox, cetri);
            jdbc.update("insert into pharmacist (id, tenant_id, name, reg_no, council_state, is_active, created_at, updated_at) values (?, ?, 'Test Pharmacist', 'REG-1', '33', true, now(), now())", pharmacist, o.tenantId());
            jdbc.update("insert into sales_print_template (id, tenant_id, code, name, paper_size, active, created_at, updated_at) values (?, ?, 'A4', 'A4', 'A4', true, now(), now()) on conflict do nothing", Uuids.v7(), o.tenantId());
            return null;
        });
        return new Stock(b.branch(), b.fy(), pharmacist, customer, amox, cetri, amoxBatch, cetriBatch);
    }

    private String confirmedOrder(SignedUp o, Stock s) throws Exception {
        // amox: 10 at 80 with 5% off and 2 free; cetri: 4 at 30.
        String id = createOrder(o, s.customer(), line(s.amox(), "10", "2", "80", "5"), line(s.cetri(), "4", "0", "30", "0"));
        call(post(BASE + "/" + id + "/confirm").header("If-Match", "\"0\""), o).andExpect(status().isOk());
        return id;
    }

    private String lineId(SignedUp o, String orderId, UUID item) {
        return TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select id::text from sales_order_line where order_id = ?::uuid and item_id = ?", String.class, orderId, item));
    }

    @Test
    void pendingPickListAndPartialInvoicesLeaveABackorder() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "ful-main", "items-terms");
        Stock s = shop(o);
        String id = confirmedOrder(o, s);
        String amoxLine = lineId(o, id, s.amox());
        String cetriLine = lineId(o, id, s.cetri());

        call(get(BASE + "/pending"), o).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].ordered").value("16")).andExpect(jsonPath("$.items[0].invoiced").value("0"))
                .andExpect(jsonPath("$.items[0].status").value("NOT_STARTED")).andExpect(jsonPath("$.items[0].pendingLines").value(2));
        // Pick list: amox needs 12 (10 + 2 free) but only 6 are in stock: a shortfall of 6 stays a backorder.
        String pick = call(get(BASE + "/" + id + "/pick-list"), o).andExpect(status().isOk()).andExpect(jsonPath("$.complete").value(false)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(pick, "$.lines[?(@.itemName=='Amoxicillin 250')].pending")).containsExactly("12");
        assertThat((List<String>) JsonPath.read(pick, "$.lines[?(@.itemName=='Amoxicillin 250')].shortfall")).containsExactly("6");
        assertThat((List<String>) JsonPath.read(pick, "$.lines[?(@.itemName=='Cetirizine 10')].shortfall")).containsExactly("0");

        // Invoice what is in stock now: 6 amox (paid) and all 4 cetri.
        String body = "{\"pharmacistId\":\"%s\",\"lines\":[{\"orderLineId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"6\"},{\"orderLineId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"4\"}]}"
                .formatted(s.pharmacist(), amoxLine, s.amoxBatch(), cetriLine, s.cetriBatch());
        UUID key = UUID.randomUUID();
        String res = call(post(BASE + "/" + id + "/invoice").contentType(JSON).header("Idempotency-Key", key.toString()).content(body), o).andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfilled").value(false)).andExpect(jsonPath("$.remaining").value("6")).andReturn().getResponse().getContentAsString();
        String invoiceId = JsonPath.read(res, "$.invoiceId");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select status || '/' || sale_type from sales_invoice where id = ?::uuid", String.class, invoiceId))).isEqualTo("POSTED/WHOLESALE");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select sales_order_id::text from sales_invoice where id = ?::uuid", String.class, invoiceId))).isEqualTo(id);
        // Stock left: amox 0, cetri 46. The order's agreed price: 80 less 5% = 76 a pack; 6 x 76 = 456 taxable for amox, 4 x 30 = 120 for cetri.
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select qty::text from stock_balance where batch_id = ?", String.class, s.amoxBatch()))).startsWith("0");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select taxable_total from sales_invoice where id = ?::uuid", java.math.BigDecimal.class, invoiceId))).isEqualByComparingTo("576");
        // Plus 12% GST: 645.12, rounded to 645.
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select grand_total from sales_invoice where id = ?::uuid", java.math.BigDecimal.class, invoiceId))).isEqualByComparingTo("645");
        // The backorder: 6 paid-or-free amox are still pending (4 paid + 2 free).
        call(get(BASE + "/pending"), o).andExpect(jsonPath("$.items[0].status").value("PARTIAL")).andExpect(jsonPath("$.items[0].pending").value("6")).andExpect(jsonPath("$.items[0].pendingLines").value(1))
                .andExpect(jsonPath("$.items[0].fulfilledPct").value(62));
        // The same key again is refused, not billed twice.
        // Stock arrives.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update stock_balance set qty = 20 where batch_id = ?", s.amoxBatch()));
        String again = "{\"pharmacistId\":\"%s\",\"lines\":[{\"orderLineId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"1\"}]}".formatted(s.pharmacist(), amoxLine, s.amoxBatch());
        call(post(BASE + "/" + id + "/invoice").contentType(JSON).header("Idempotency-Key", key.toString()).content(again), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_ORDER_INVOICE_REPLAYED"));
        // The order's reservation shrank to what is left.
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select coalesce(sum(qty), 0)::text from stock_reservation where source_id = ?::uuid and status = 'ACTIVE'", String.class, id))).startsWith("6");

        // Invoice the rest, the free quantity too.
        String rest = "{\"pharmacistId\":\"%s\",\"lines\":[{\"orderLineId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"4\",\"freeQty\":\"2\"}]}".formatted(s.pharmacist(), amoxLine, s.amoxBatch());
        call(post(BASE + "/" + id + "/invoice").contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(rest), o).andExpect(status().isOk()).andExpect(jsonPath("$.fulfilled").value(true))
                .andExpect(jsonPath("$.remaining").value("0"));
        call(get(BASE + "/pending"), o).andExpect(jsonPath("$.totalItems").value(0));
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from stock_reservation where source_id = ?::uuid and status = 'ACTIVE'", Integer.class, id))).isEqualTo(0);
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from audit_log where entity_type = 'SALES_ORDER' and entity_id = ? and action = 'UPDATE'", Integer.class, id))).isGreaterThanOrEqualTo(3);
    }

    @Test
    void refusalsValidationAndPermissions() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "ful-rules", "items-terms");
        Stock s = shop(o);
        String id = confirmedOrder(o, s);
        String amoxLine = lineId(o, id, s.amox());
        String base = "{\"pharmacistId\":\"%s\",\"lines\":[{\"orderLineId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"%s\"}]}";
        // More than pending, a bad quantity, no lines, a batch of another medicine.
        call(post(BASE + "/" + id + "/invoice").contentType(JSON).content(base.formatted(s.pharmacist(), amoxLine, s.amoxBatch(), "11")), o).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_QTY_EXCEEDS_PENDING"));
        call(post(BASE + "/" + id + "/invoice").contentType(JSON).content(base.formatted(s.pharmacist(), amoxLine, s.amoxBatch(), "abc")), o).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_QTY_INVALID"));
        call(post(BASE + "/" + id + "/invoice").contentType(JSON).content("{\"pharmacistId\":\"%s\",\"lines\":[]}".formatted(s.pharmacist())), o).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_INVOICE_LINES_REQUIRED"));
        call(post(BASE + "/" + id + "/invoice").contentType(JSON).content(base.formatted(s.pharmacist(), amoxLine, s.cetriBatch(), "1")), o).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_BATCH_INVALID"));
        // More than the batch holds: the invoice's own refusal, and nothing is written.
        call(post(BASE + "/" + id + "/invoice").contentType(JSON).content(base.formatted(s.pharmacist(), amoxLine, s.amoxBatch(), "7")), o).andExpect(status().is4xxClientError());
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from sales_invoice", Integer.class))).isEqualTo(0);
        // A draft or cancelled order can't be invoiced.
        String draft = createOrder(o, s.customer(), line(s.amox(), "1", "0", "80", "0"));
        call(post(BASE + "/" + draft + "/invoice").contentType(JSON).content(base.formatted(s.pharmacist(), lineId(o, draft, s.amox()), s.amoxBatch(), "1")), o).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_CONFIRMED"));
        call(get(BASE + "/pending?q=a"), o).andExpect(status().isBadRequest());
        call(get(BASE + "/pending?q=gamma"), o).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/pending?q=zzzz"), o).andExpect(jsonPath("$.totalItems").value(0));

        // Another business sees nothing and can't reach this order; the wrong role is refused.
        SignedUp other = CrossTenantSupport.signUp(mvc, "ful-other", "items-terms");
        call(get(BASE + "/pending"), other).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/" + id + "/pick-list"), other).andExpect(status().isNotFound());
        call(post(BASE + "/" + id + "/invoice").contentType(JSON).content(base.formatted(s.pharmacist(), amoxLine, s.amoxBatch(), "1")), other).andExpect(status().isNotFound());
        String operator = staff(o, "BILLING_OPERATOR", s.branch());
        mvc.perform(get(BASE + "/" + id + "/pick-list").header("Authorization", operator)).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/pending")).andExpect(status().isUnauthorized());
    }

    private static final String CHALLANS = "/api/v1/delivery-challans";

    private String challan(SignedUp o, String orderId, boolean send, String... lines) throws Exception {
        String res = call(post(CHALLANS).contentType(JSON).content("{\"orderId\":\"%s\",\"parcels\":1,\"lines\":[%s]}".formatted(orderId, String.join(",", lines))), o).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        if (send) {
            call(post(CHALLANS + "/" + id + "/dispatch").contentType(JSON).header("If-Match", "\"0\"").content("{}"), o).andExpect(status().isOk());
        }
        return id;
    }

    private static String sent(String orderLineId, String qty, String free) {
        return "{\"orderLineId\":\"%s\",\"qty\":\"%s\",\"freeQty\":\"%s\"}".formatted(orderLineId, qty, free);
    }

    private static String batch(String orderLineId, UUID batch, String qty, String free) {
        return "{\"orderLineId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"%s\",\"freeQty\":\"%s\"}".formatted(orderLineId, batch, qty, free);
    }

    private static String bill(Stock s, List<String> challans, String... lines) {
        return "{\"challanIds\":[%s],\"pharmacistId\":\"%s\",\"lines\":[%s]}".formatted(String.join(",", challans.stream().map(c -> "\"" + c + "\"").toList()), s.pharmacist(), String.join(",", lines));
    }

    @Test
    void oneInvoiceBillsExactlyWhatTheChallansCarriedAndOnlyOnce() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "ful-dc", "items-terms");
        Stock s = shop(o);
        series(o, s.branch(), s.fy(), "DC", "DC");
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update stock_balance set qty = 8 where batch_id = ?", s.amoxBatch()));
        String order = confirmedOrder(o, s);
        String amox = lineId(o, order, s.amox());
        String cetri = lineId(o, order, s.cetri());
        String first = challan(o, order, true, sent(amox, "4", "1"));
        String second = challan(o, order, true, sent(amox, "2", "0"), sent(cetri, "4", "0"));
        String packed = challan(o, order, false, sent(amox, "1", "0"));

        // The plan: both sent challans are offered, the packed one isn't; ticking both adds them up.
        call(get(CHALLANS + "/" + first + "/invoice-plan"), o).andExpect(status().isOk()).andExpect(jsonPath("$.ready").value(true)).andExpect(jsonPath("$.challans.length()").value(2))
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].qty").value("4")).andExpect(jsonPath("$.lines[0].freeQty").value("1"))
                .andExpect(jsonPath("$.lines[0].batches[0].qty").value("4")).andExpect(jsonPath("$.lines[0].batches[0].freeQty").value("1"));
        call(get(CHALLANS + "/" + first + "/invoice-plan").param("challanIds", first, second), o).andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.lines[0].qty").value("6"));
        call(get(CHALLANS + "/" + packed + "/invoice-plan"), o).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_NOT_SENT"));

        // Not a unit less or more than was sent, and nothing left out.
        String[][] wrong = { { batch(amox, s.amoxBatch(), "5", "1"), batch(cetri, s.cetriBatch(), "4", "0") }, { batch(amox, s.amoxBatch(), "7", "1"), batch(cetri, s.cetriBatch(), "4", "0") },
                { batch(amox, s.amoxBatch(), "6", "1") }, { batch(amox, s.amoxBatch(), "6", "0"), batch(cetri, s.cetriBatch(), "4", "0") } };
        for (String[] lines : wrong) {
            call(post(CHALLANS + "/invoice").contentType(JSON).content(bill(s, List.of(first, second), lines)), o).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("SALES_CHALLAN_INVOICE_QTY_MISMATCH"));
        }
        call(post(CHALLANS + "/invoice").contentType(JSON).content(bill(s, List.of(packed), batch(amox, s.amoxBatch(), "1", "0"))), o).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_NOT_SENT"));

        // One invoice for both: 6 paid and 1 free amox, 4 cetri.
        String key = UUID.randomUUID().toString();
        String body = bill(s, List.of(first, second), batch(amox, s.amoxBatch(), "6", "1"), batch(cetri, s.cetriBatch(), "4", "0"));
        String made = call(post(CHALLANS + "/invoice").contentType(JSON).header("Idempotency-Key", key).content(body), o).andExpect(status().isOk()).andExpect(jsonPath("$.remaining").value("5"))
                .andReturn().getResponse().getContentAsString();
        String invoiceId = JsonPath.read(made, "$.invoiceId");
        String invoiceNo = JsonPath.read(made, "$.invoiceNo");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select taxable_total from sales_invoice where id = ?::uuid", java.math.BigDecimal.class, invoiceId))).isEqualByComparingTo("576");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select qty from stock_balance where batch_id = ?", java.math.BigDecimal.class, s.amoxBatch()))).isEqualByComparingTo("1");
        call(get(CHALLANS + "/" + first), o).andExpect(jsonPath("$.invoiceNo").value(invoiceNo)).andExpect(jsonPath("$.invoiceId").value(invoiceId));
        // The same request again gives the same invoice; a new one is refused; nothing is billed twice.
        call(post(CHALLANS + "/invoice").contentType(JSON).header("Idempotency-Key", key).content(body), o).andExpect(status().isOk()).andExpect(jsonPath("$.invoiceId").value(invoiceId)).andExpect(jsonPath("$.remaining").value("5"));
        call(post(CHALLANS + "/invoice").contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(bill(s, List.of(second), batch(amox, s.amoxBatch(), "2", "0"), batch(cetri, s.cetriBatch(), "4", "0"))), o)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_ALREADY_INVOICED"));
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from sales_invoice", Integer.class))).isEqualTo(1);
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from audit_log where entity_type = 'DELIVERY_CHALLAN' and entity_id in (?, ?) and summary like 'Invoiced%'", Integer.class, first, second))).isEqualTo(2);
    }

    @Test
    void goodsInvoicedFromTheOrderCantBeBilledAgainFromTheirChallan() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "ful-dc2", "items-terms");
        Stock s = shop(o);
        series(o, s.branch(), s.fy(), "DC", "DC");
        String order = confirmedOrder(o, s);
        String cetri = lineId(o, order, s.cetri());
        String sent = challan(o, order, true, sent(cetri, "4", "0"));
        call(post(BASE + "/" + order + "/invoice").contentType(JSON).content("{\"pharmacistId\":\"%s\",\"lines\":[%s]}".formatted(s.pharmacist(), batch(cetri, s.cetriBatch(), "3", "0"))), o).andExpect(status().isOk());
        call(get(CHALLANS + "/" + sent + "/invoice-plan"), o).andExpect(jsonPath("$.ready").value(false)).andExpect(jsonPath("$.lines[0].overOrder").value("3"));
        call(post(CHALLANS + "/invoice").contentType(JSON).content(bill(s, List.of(sent), batch(cetri, s.cetriBatch(), "4", "0"))), o).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_QTY_EXCEEDS_PENDING"));

        // Challans of two orders don't share an invoice; other people can't see or bill them.
        String otherOrder = confirmedOrder(o, s);
        String elsewhere = challan(o, otherOrder, true, sent(lineId(o, otherOrder, s.cetri()), "1", "0"));
        call(post(CHALLANS + "/invoice").contentType(JSON).content(bill(s, List.of(sent, elsewhere), batch(cetri, s.cetriBatch(), "4", "0"))), o).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_ORDER_MIXED"));
        SignedUp other = CrossTenantSupport.signUp(mvc, "ful-dc3", "items-terms");
        call(get(CHALLANS + "/" + sent + "/invoice-plan"), other).andExpect(status().isNotFound());
        call(post(CHALLANS + "/invoice").contentType(JSON).content(bill(s, List.of(sent), batch(cetri, s.cetriBatch(), "4", "0"))), other).andExpect(status().isNotFound());
        String operator = staff(o, "BILLING_OPERATOR", s.branch());
        mvc.perform(get(CHALLANS + "/" + sent + "/invoice-plan").header("Authorization", operator)).andExpect(status().isForbidden());
        mvc.perform(post(CHALLANS + "/invoice").contentType(JSON).header("Authorization", operator).content(bill(s, List.of(sent), batch(cetri, s.cetriBatch(), "4", "0")))).andExpect(status().isForbidden());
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
