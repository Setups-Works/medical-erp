package com.setupsworks.marunthagam.modules.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Clock;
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
 * Chain indents (/purchase/indents, PUR-20) and the stock transfers they use, on PostgreSQL 17: an outlet raises, edits,
 * submits and cancels; head office sees every outlet, puts lines from several outlets on one purchase order or sends them
 * from a warehouse (earliest expiry first, in transit until the outlet receives); lines are handled once; min / max
 * suggestions; status per outlet; another business sees nothing and the other permissions hold. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class IndentIntegrationTest {

    private static final String BASE = "/api/v1/indents";
    private static final String TRANSFERS = "/api/v1/stock-transfers";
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

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    /** The shape every test starts from: head office (warehouse), outlets A and B, series for everything, two medicines. */
    private record World(SignedUp owner, Books books, UUID outletA, UUID outletB, UUID supplier, UUID paracetamol, UUID cetirizine,
            String managerA, String managerB) {
    }

    private World world(String label) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, label, "items-terms");
        Books books = books(owner);
        UUID a = branch(owner, books.company(), "Outlet A", "OUTA");
        UUID b = branch(owner, books.company(), "Outlet B", "OUTB");
        int n = 0;
        for (UUID br : List.of(books.branch(), a, b)) {
            n++; // a prefix is unique within a financial year
            series(owner, br, books.fy(), "IND", "I" + n);
            series(owner, br, books.fy(), "STF", "T" + n);
            series(owner, br, books.fy(), "PO", "P" + n);
        }
        UUID supplier = party(owner, "SUPPLIER", "Test Wholesaler", true);
        return new World(owner, books, a, b, supplier, item(owner, "Test Paracetamol 500", true), item(owner, "Test Cetirizine 10", true),
                staff(owner, "BRANCH_MANAGER", a), staff(owner, "BRANCH_MANAGER", b));
    }

    private static String indent(UUID branch, String neededBy, String... lines) {
        StringBuilder sb = new StringBuilder("{");
        if (branch != null) {
            sb.append("\"branchId\":\"").append(branch).append("\",");
        }
        if (neededBy != null) {
            sb.append("\"neededBy\":\"").append(neededBy).append("\",");
        }
        return sb.append("\"notes\":\"Weekly top-up\",\"lines\":[").append(String.join(",", lines)).append("]}").toString();
    }

    private static String il(UUID item, String qty) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\"}".formatted(item, qty);
    }

    private String raise(String bearer, UUID branch, String... lines) throws Exception {
        String res = mvc.perform(post(BASE).header("Authorization", bearer).contentType(JSON).content(indent(branch, null, lines)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private void submit(String bearer, String id) throws Exception {
        mvc.perform(post(BASE + "/" + id + "/submit").header("Authorization", bearer).header("If-Match", "\"0\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    private ResultActions get1(String bearer, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer));
    }

    private ResultActions post1(String bearer, String url, String json) throws Exception {
        return mvc.perform(post(url).header("Authorization", bearer).contentType(JSON).content(json));
    }

    /** Stock at a branch: one batch with the given expiry offset (days from today) and quantity. */
    private UUID stock(SignedUp who, UUID branch, UUID item, String batchNo, int expiryInDays, String qty) {
        UUID batch = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, purchase_rate, landed_cost,
                                       created_at, updated_at)
                    values (?, ?, ?, ?, ?, current_date + ?, 50, 30, 30, now(), now())""", batch, who.tenantId(), branch, item,
                    batchNo, expiryInDays);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, ?::numeric, now(), now())",
                    batch, who.tenantId(), branch, qty);
            return null;
        });
        return batch;
    }

    private String onHand(SignedUp who, UUID branch, UUID item) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject("""
                select coalesce(sum(s.qty), 0)::text from stock_balance s join batch b on b.id = s.batch_id
                 where s.branch_id = ? and b.item_id = ?""", String.class, branch, item));
    }

    private void levels(SignedUp who, UUID branch, UUID item, String min, String max) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item_branch_setting (id, tenant_id, branch_id, item_id, min_qty, max_qty, created_at, updated_at)
                values (?, ?, ?, ?, ?::numeric, ?::numeric, now(), now())""", Uuids.v7(), who.tenantId(), branch, item, min, max));
    }

    // ---------------------------------------------------------------- tests

    @Test
    void anOutletRaisesChangesSubmitsAndCancelsAndSeesOnlyItsOwn() throws Exception {
        World w = world("indmain");
        String created = post1(w.managerA(), BASE, indent(w.outletA(), null, il(w.paracetamol(), "10"), il(w.cetirizine(), "4")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("I")))
                .andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.lines[0].qty").value("10"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        // The same key never makes a second indent.
        UUID key = UUID.randomUUID();
        String first = mvc.perform(post(BASE).header("Authorization", w.managerA()).header("Idempotency-Key", key.toString())
                .contentType(JSON).content(indent(w.outletA(), null, il(w.paracetamol(), "3")))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        mvc.perform(post(BASE).header("Authorization", w.managerA()).header("Idempotency-Key", key.toString())
                .contentType(JSON).content(indent(w.outletA(), null, il(w.paracetamol(), "3")))).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value((String) JsonPath.read(first, "$.id")));

        // Validation.
        post1(w.managerA(), BASE, indent(w.outletA(), null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_LINES_REQUIRED"));
        post1(w.managerA(), BASE, indent(w.outletA(), null, il(w.paracetamol(), "0"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_QTY_INVALID"));
        post1(w.managerA(), BASE, indent(w.outletA(), null, il(w.paracetamol(), "1"), il(w.paracetamol(), "2")))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PURCHASE_INDENT_DUPLICATE_ITEM"));
        post1(w.managerA(), BASE, indent(w.outletA(), "2020-01-01", il(w.paracetamol(), "1"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_NEEDED_BY_INVALID"));
        post1(w.managerA(), BASE, indent(w.outletB(), null, il(w.paracetamol(), "1"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_BRANCH_INVALID"));
        post1(w.managerA(), BASE, indent(w.outletA(), null, il(UUID.randomUUID(), "1"))).andExpect(status().isNotFound());

        // Change the draft (If-Match), then submit.
        mvc.perform(put(BASE + "/" + id).header("Authorization", w.managerA()).header("If-Match", "\"0\"").contentType(JSON)
                .content(indent(w.outletA(), null, il(w.paracetamol(), "12")))).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].qty").value("12"));
        mvc.perform(put(BASE + "/" + id).header("Authorization", w.managerA()).header("If-Match", "\"0\"").contentType(JSON)
                .content(indent(w.outletA(), null, il(w.paracetamol(), "5")))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        mvc.perform(post(BASE + "/" + id + "/submit").header("Authorization", w.managerA()).header("If-Match", "\"1\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
        mvc.perform(put(BASE + "/" + id).header("Authorization", w.managerA()).header("If-Match", "\"2\"").contentType(JSON)
                .content(indent(w.outletA(), null, il(w.paracetamol(), "5")))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_NOT_DRAFT"));

        // Outlet B raises its own; A's manager never sees it, the owner sees both with the status per outlet.
        String b = raise(w.managerB(), w.outletB(), il(w.paracetamol(), "7"));
        get1(w.managerA(), BASE + "/" + b).andExpect(status().isNotFound());
        get1(w.managerA(), BASE).andExpect(jsonPath("$.items[?(@.branchName=='Outlet B')]").isEmpty());
        get1(w.owner().bearer(), BASE + "/" + b).andExpect(status().isOk()).andExpect(jsonPath("$.branchName").value("Outlet B"));
        get1(w.owner().bearer(), BASE + "?status=SUBMITTED").andExpect(jsonPath("$.totalItems").value(1));
        get1(w.owner().bearer(), BASE + "?status=NOPE").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_STATUS_INVALID"));
        get1(w.owner().bearer(), BASE + "/outlet-status").andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.branchName=='Outlet A')].byStatus.SUBMITTED").value(org.hamcrest.Matchers.contains(1)))
                .andExpect(jsonPath("$[?(@.branchName=='Outlet B')].byStatus.DRAFT").value(org.hamcrest.Matchers.contains(1)));
        get1(w.managerA(), BASE + "/outlet-status").andExpect(jsonPath("$.length()").value(1));

        // The outlet withdraws a submitted indent head office has not started on.
        mvc.perform(post(BASE + "/" + id + "/cancel").header("Authorization", w.managerA()).header("If-Match", "\"2\"").contentType(JSON)
                .content("{\"reason\":\"no\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_REASON_INVALID"));
        mvc.perform(post(BASE + "/" + id + "/cancel").header("Authorization", w.managerA()).header("If-Match", "\"2\"").contentType(JSON)
                .content("{\"reason\":\"Raised twice by mistake\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(count(w.owner(), "select count(*) from audit_log where entity_type = 'INDENT'")).isGreaterThanOrEqualTo(5);
    }

    @Test
    void headOfficePutsLinesFromSeveralOutletsOnOnePurchaseOrderAndEachLineIsHandledOnce() throws Exception {
        World w = world("indpo");
        String a = raise(w.managerA(), w.outletA(), il(w.paracetamol(), "10"), il(w.cetirizine(), "4"));
        String b = raise(w.managerB(), w.outletB(), il(w.paracetamol(), "15"));
        submit(w.managerA(), a);
        submit(w.managerB(), b);

        // Only head office (consolidate) sees the consolidation.
        get1(w.managerA(), BASE + "/consolidation").andExpect(status().isForbidden());
        String list = get1(w.owner().bearer(), BASE + "/consolidation?warehouseBranchId=" + w.books().branch()).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[?(@.itemName=='Test Paracetamol 500')].totalQty").value(org.hamcrest.Matchers.contains("25")))
                .andExpect(jsonPath("$.items[?(@.itemName=='Test Paracetamol 500')].outlets.length()").value(org.hamcrest.Matchers.contains(2)))
                .andReturn().getResponse().getContentAsString();
        List<String> lineIds = JsonPath.read(list, "$.items[*].outlets[*].lineId");
        assertThat(lineIds).hasSize(3);
        String body = ("{\"lineIds\":%s,\"supplierId\":\"%s\",\"deliveryBranchId\":\"" + w.books().branch() + "\",\"rates\":[{\"itemId\":\"%s\",\"rate\":\"2.5\"},{\"itemId\":\"%s\",\"rate\":\"4\"}]}")
                .formatted("[\"" + String.join("\",\"", lineIds) + "\"]", w.supplier(), w.paracetamol(), w.cetirizine());

        post1(w.owner().bearer(), BASE + "/consolidation/purchase-order", body.replace(",{\"itemId\":\"" + w.cetirizine() + "\",\"rate\":\"4\"}", ""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_INDENT_RATE_REQUIRED"));
        post1(w.owner().bearer(), BASE + "/consolidation/purchase-order", body).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines").value(2)).andExpect(jsonPath("$.purchaseOrderNo").value(org.hamcrest.Matchers.startsWith("P")))
                .andExpect(jsonPath("$.indentIds.length()").value(2));
        // One draft order with the summed quantities.
        assertThat(count(w.owner(), "select count(*) from purchase_order")).isEqualTo(1);
        assertThat(TenantContext.callAs(w.owner().tenantId(), w.owner().userId(), () -> jdbc.queryForObject(
                "select qty::text from purchase_order_line l join item i on i.id = l.item_id where i.name = 'Test Paracetamol 500'", String.class)))
                .startsWith("25");
        // Both indents are fulfilled and show the order against each line.
        get1(w.managerA(), BASE + "/" + a).andExpect(jsonPath("$.status").value("FULFILLED"))
                .andExpect(jsonPath("$.lines[0].fulfilment").value("PURCHASE"))
                .andExpect(jsonPath("$.lines[0].purchaseOrder.docNo").value(org.hamcrest.Matchers.startsWith("P")));
        get1(w.managerB(), BASE + "/" + b).andExpect(jsonPath("$.status").value("FULFILLED"));
        // A line is handled once.
        post1(w.owner().bearer(), BASE + "/consolidation/purchase-order", body).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_LINE_NOT_OPEN"));
        assertThat(count(w.owner(), "select count(*) from purchase_order")).isEqualTo(1);
        // An outlet manager can't consolidate.
        post1(w.managerA(), BASE + "/consolidation/purchase-order", body).andExpect(status().isForbidden());
    }

    @SuppressWarnings("unchecked")
    @Test
    void headOfficeSendsFromTheWarehouseEarliestExpiryFirstAndTheOutletReceivesIt() throws Exception {
        World w = world("indtr");
        SignedUp o = w.owner();
        UUID early = stock(o, w.books().branch(), w.paracetamol(), "B-EARLY", 40, "8");
        UUID late = stock(o, w.books().branch(), w.paracetamol(), "B-LATE", 400, "20");
        stock(o, w.books().branch(), w.paracetamol(), "B-GONE", -5, "50"); // expired: never sent
        String id = raise(w.managerA(), w.outletA(), il(w.paracetamol(), "12"), il(w.cetirizine(), "5"));
        submit(w.managerA(), id);
        String detail = get1(w.managerA(), BASE + "/" + id).andReturn().getResponse().getContentAsString();
        String paraLine = ((List<String>) JsonPath.read(detail, "$.lines[?(@.itemName=='Test Paracetamol 500')].id")).get(0);
        String cetLine = ((List<String>) JsonPath.read(detail, "$.lines[?(@.itemName=='Test Cetirizine 10')].id")).get(0);

        // Rules before anything moves.
        post1(o.bearer(), BASE + "/consolidation/transfer", send(id, w.outletA(), paraLine, "1")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_SAME_BRANCH"));
        post1(o.bearer(), BASE + "/consolidation/transfer", send(id, w.books().branch(), paraLine, "13")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_INDENT_QTY_ABOVE_ASKED"));
        post1(o.bearer(), BASE + "/consolidation/transfer", send(id, w.books().branch(), cetLine, "5")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_INSUFFICIENT_STOCK"));
        assertThat(count(o, "select count(*) from stock_transfer")).isZero();
        assertThat(onHand(o, w.books().branch(), w.paracetamol())).startsWith("78");

        // 12 units: all 8 of the earliest batch, then 4 of the later one; the expired batch is untouched.
        String sent = post1(o.bearer(), BASE + "/consolidation/transfer", send(id, w.books().branch(), paraLine, "12")).andExpect(status().isOk())
                .andExpect(jsonPath("$.stockTransferNo").value(org.hamcrest.Matchers.startsWith("T"))).andReturn().getResponse().getContentAsString();
        String transfer = JsonPath.read(sent, "$.stockTransferId");
        assertThat(onHand(o, w.books().branch(), w.paracetamol())).startsWith("66");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject(
                "select qty::text from stock_balance where batch_id = ?", String.class, early))).startsWith("0");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject(
                "select qty::text from stock_balance where batch_id = ?", String.class, late))).startsWith("16");
        assertThat(count(o, "select count(*) from inventory_movement where movement_type = 'TRANSFER_OUT' and source_id = '" + transfer + "'")).isEqualTo(2);
        get1(w.managerA(), BASE + "/" + id).andExpect(jsonPath("$.status").value("PARTIAL"))
                .andExpect(jsonPath("$.lines[?(@.itemName=='Test Paracetamol 500')].stockTransfer.status").value(org.hamcrest.Matchers.contains("IN_TRANSIT")));
        // Head office declines what it cannot supply.
        post1(o.bearer(), BASE + "/lines/" + cetLine + "/decline", "{\"reason\":\"x\"}").andExpect(status().isBadRequest());
        post1(o.bearer(), BASE + "/lines/" + cetLine + "/decline", "{\"reason\":\"Out of stock at the warehouse\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FULFILLED"))
                .andExpect(jsonPath("$.lines[?(@.itemName=='Test Cetirizine 10')].declinedReason").value(org.hamcrest.Matchers.contains("Out of stock at the warehouse")));
        post1(o.bearer(), BASE + "/lines/" + cetLine + "/decline", "{\"reason\":\"Again\"}").andExpect(status().isConflict());

        // The outlet receives it; the other outlet's manager may not.
        get1(w.managerB(), TRANSFERS + "/" + transfer).andExpect(status().isOk()); // transfers are visible to staff with the view permission
        mvc.perform(post(TRANSFERS + "/" + transfer + "/receive").header("Authorization", w.managerB()).header("If-Match", "\"0\""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_TRANSFER_BRANCH_INVALID"));
        mvc.perform(post(TRANSFERS + "/" + transfer + "/receive").header("Authorization", w.managerA()).header("If-Match", "\"0\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RECEIVED"));
        assertThat(onHand(o, w.outletA(), w.paracetamol())).startsWith("12");
        assertThat(count(o, "select count(*) from inventory_movement where movement_type = 'TRANSFER_IN' and source_id = '" + transfer + "'")).isEqualTo(2);
        mvc.perform(post(TRANSFERS + "/" + transfer + "/receive").header("Authorization", w.managerA()).header("If-Match", "\"1\""))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_TRANSFER_NOT_IN_TRANSIT"));
        get1(w.managerA(), TRANSFERS + "?toBranchId=" + w.outletA()).andExpect(jsonPath("$.totalItems").value(1));
        // Total stock across the business is unchanged by the move.
        assertThat(count(o, "select count(*) from stock_transfer where status = 'RECEIVED'")).isEqualTo(1);
    }

    @Test
    void aManualTransferCanBeCancelledInTransitAndTheStockComesBack() throws Exception {
        World w = world("indcan");
        SignedUp o = w.owner();
        UUID batch = stock(o, w.books().branch(), w.paracetamol(), "B-1", 100, "30");
        String body = "{\"fromBranchId\":\"%s\",\"toBranchId\":\"%s\",\"notes\":\"Shelf top-up\",\"lines\":[{\"itemId\":\"%s\",\"qty\":\"10\"}]}"
                .formatted(w.books().branch(), w.outletA(), w.paracetamol());
        String res = post1(o.bearer(), TRANSFERS, body).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("IN_TRANSIT"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        assertThat(onHand(o, w.books().branch(), w.paracetamol())).startsWith("20");
        post1(o.bearer(), TRANSFERS, body.replace("\"qty\":\"10\"", "\"qty\":\"999\"")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_INSUFFICIENT_STOCK"));
        post1(o.bearer(), TRANSFERS, body.replace(w.outletA().toString(), w.books().branch().toString())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_TRANSFER_BRANCHES_INVALID"));
        post1(o.bearer(), TRANSFERS, body.replace("\"qty\":\"10\"", "\"qty\":\"0\"")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_TRANSFER_QTY_INVALID"));
        mvc.perform(post(TRANSFERS + "/" + id + "/cancel").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"reason\":\"Wrong outlet\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(onHand(o, w.books().branch(), w.paracetamol())).startsWith("30");
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject(
                "select qty::text from stock_balance where batch_id = ?", String.class, batch))).startsWith("30");
        // The ledger holds the OUT and the IN that cancels it; nothing was updated in place.
        assertThat(count(o, "select count(*) from inventory_movement where source_type = 'STOCK_TRANSFER' and source_id = '" + id + "'")).isEqualTo(2);
        assertThat(count(o, "select coalesce(sum(qty_change), 0) from inventory_movement where source_type = 'STOCK_TRANSFER' and source_id = '" + id + "'")).isZero();
    }

    /** INV-08: the challan facts of a transfer, and a transfer between two GSTINs is flagged as a supply. */
    @Test
    void aTransferCarriesTheChallanFactsAndFlagsASupplyBetweenRegistrations() throws Exception {
        World w = world("indchal");
        SignedUp o = w.owner();
        stock(o, w.books().branch(), w.paracetamol(), "B-1", 100, "30");
        get1(o.bearer(), TRANSFERS + "/options").andExpect(status().isOk()).andExpect(jsonPath("$.fromBranches.length()").value(3))
                .andExpect(jsonPath("$.canManage").value(true));
        get1(w.managerA(), TRANSFERS + "/options").andExpect(jsonPath("$.fromBranches.length()").value(1)).andExpect(jsonPath("$.toBranches.length()").value(3));
        String body = "{\"fromBranchId\":\"%s\",\"toBranchId\":\"%s\",\"lines\":[{\"itemId\":\"%s\",\"qty\":\"4\"}]}";
        // Same company and GSTIN: a movement, no tax.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update company set registration_type = 'REGULAR', pan = 'BBBBB1111B', gstin = '33BBBBB1111B1ZU'"));
        post1(o.bearer(), TRANSFERS, body.formatted(w.books().branch(), w.outletA(), w.paracetamol())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.supply").value("SAME_REGISTRATION")).andExpect(jsonPath("$.taxInvoiceNeeded").value(false))
                .andExpect(jsonPath("$.from.gstin").value("33BBBBB1111B1ZU")).andExpect(jsonPath("$.from.address").value(org.hamcrest.Matchers.containsString("Test Street")))
                .andExpect(jsonPath("$.lines[0].value").value("120.00")).andExpect(jsonPath("$.totalValue").value("120.00"));
        // A branch of another registration: the transfer is a supply and says a tax invoice is needed.
        UUID company2 = Uuids.v7();
        UUID other = Uuids.v7();
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, gstin, pan, address_line1, pin, city, state_code, is_primary, created_at, updated_at)
                    values (?, ?, 'REGULAR', 'Second Medicals', '27AAAAA0000A1Z2', 'AAAAA0000A', '9 Test Road', '400001', 'Mumbai', '27', false, now(), now())""", company2, o.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Mumbai shop', 'MUM', false, '9 Test Road', '400001', 'Mumbai', '27', now(), now())""", other, o.tenantId(), company2);
            return null;
        });
        post1(o.bearer(), TRANSFERS, body.formatted(w.books().branch(), other, w.paracetamol())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.supply").value("BETWEEN_REGISTRATIONS")).andExpect(jsonPath("$.taxInvoiceNeeded").value(true))
                .andExpect(jsonPath("$.to.gstin").value("27AAAAA0000A1Z2")).andExpect(jsonPath("$.to.legalName").value("Second Medicals"));
    }

    /** INV-08 between two GSTINs: the tax invoice, its number, IGST, both branches' books, GSTR-1 of the sender and the credit of the receiver. */
    @Test
    void aTransferBetweenTwoGstinsGetsATaxInvoiceThatReachesTheReturnsAndTheBooks() throws Exception {
        World w = world("indtti");
        SignedUp o = w.owner();
        stock(o, w.books().branch(), w.paracetamol(), "B-1", 100, "30");
        UUID company2 = Uuids.v7();
        UUID mumbai = Uuids.v7();
        UUID rate = Uuids.v7();
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("update company set registration_type = 'REGULAR', pan = 'BBBBB1111B', gstin = '33BBBBB1111B1ZU'");
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, gstin, pan, address_line1, pin, city, state_code, is_primary, created_at, updated_at)
                    values (?, ?, 'REGULAR', 'Second Medicals', '27AAAAA0000A1Z2', 'AAAAA0000A', '9 Test Road', '400001', 'Mumbai', '27', false, now(), now())""", company2, o.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Mumbai shop', 'MUM', false, '9 Test Road', '400001', 'Mumbai', '27', now(), now())""", mumbai, o.tenantId(), company2);
            return null;
        });
        String body = "{\"fromBranchId\":\"%s\",\"toBranchId\":\"%s\",\"lines\":[{\"itemId\":\"%s\",\"qty\":\"4\"}]}";
        String sameId = JsonPath.read(post1(o.bearer(), TRANSFERS, body.formatted(w.books().branch(), w.outletA(), w.paracetamol())).andReturn().getResponse().getContentAsString(), "$.id");
        post1(o.bearer(), TRANSFERS + "/" + sameId + "/tax-invoice", "").andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("TAXATION_TRANSFER_SAME_GSTIN"));

        String id = JsonPath.read(post1(o.bearer(), TRANSFERS, body.formatted(w.books().branch(), mumbai, w.paracetamol())).andReturn().getResponse().getContentAsString(), "$.id");
        String url = TRANSFERS + "/" + id + "/tax-invoice";
        get1(o.bearer(), url).andExpect(status().isNotFound());
        // No HSN, then no rate, then no number series: each says what to set up, and nothing is written.
        post1(o.bearer(), url, "").andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("TAXATION_TRANSFER_RATE_MISSING"));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update item set hsn_code = '30049099' where id = ?", w.paracetamol()));
        post1(o.bearer(), url, "").andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("TAXATION_TRANSFER_RATE_MISSING"));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("insert into tax_rate (id, tenant_id, rate, cess, valid_from, created_at, updated_at) values (?, ?, 5, 0, current_date - 400, now(), now())", rate, o.tenantId());
            jdbc.update("insert into hsn_tax (id, tenant_id, hsn, tax_rate_id, valid_from, created_at, updated_at) values (?, ?, '30049099', ?, current_date - 400, now(), now())", Uuids.v7(), o.tenantId(), rate);
            return null;
        });
        post1(o.bearer(), url, "").andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"));
        assertThat(count(o, "select count(*) from transfer_invoice")).isZero();
        series(o, w.books().branch(), w.books().fy(), "TTI", "TT");

        // 4 at 30 = 120, 5% IGST = 6 (another state).
        String made = post1(o.bearer(), url, "").andExpect(status().isOk()).andExpect(jsonPath("$.interState").value(true)).andExpect(jsonPath("$.taxableTotal").value("120.00"))
                .andExpect(jsonPath("$.igstTotal").value("6.00")).andExpect(jsonPath("$.cgstTotal").value("0.00")).andExpect(jsonPath("$.grandTotal").value("126.00"))
                .andExpect(jsonPath("$.placeOfSupply").value("27")).andExpect(jsonPath("$.to.gstin").value("27AAAAA0000A1Z2")).andExpect(jsonPath("$.canCancel").value(true))
                .andReturn().getResponse().getContentAsString();
        String docNo = JsonPath.read(made, "$.docNo");
        post1(o.bearer(), url, "").andExpect(status().isOk()).andExpect(jsonPath("$.docNo").value(docNo));
        assertThat(count(o, "select count(*) from transfer_invoice")).isEqualTo(1);
        // Two vouchers that balance, and the inter-branch account nets to nothing.
        assertThat(count(o, "select count(*) from voucher where source_type = 'TRANSFER_INVOICE'")).isEqualTo(2);
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("""
                select coalesce(sum(case when e.side = 'DR' then e.amount else -e.amount end), -1) from voucher_entry e
                  join ledger_account a on a.id = e.ledger_id where a.system_code = 'INTER_BRANCH'""", java.math.BigDecimal.class))).isEqualByComparingTo("0");

        // While the invoice is live the transfer can't be cancelled; only the sender's people may cancel the invoice.
        mvc.perform(post(TRANSFERS + "/" + id + "/cancel").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(JSON).content("{\"reason\":\"Wrong branch\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_TRANSFER_INVOICED"));
        post1(w.managerA(), url + "/cancel", "{\"reason\":\"Wrong branch\"}").andExpect(status().isForbidden());
        post1(o.bearer(), url + "/cancel", "{\"reason\":\"x\"}").andExpect(status().isBadRequest());
        post1(o.bearer(), url + "/cancel", "{\"reason\":\"Wrong quantity\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(count(o, "select count(*) from voucher where source_type = 'TRANSFER_INVOICE'")).isEqualTo(4);

        // Made again: a new number. The sender's GSTR-1 has it; the receiver's credit waits for the goods.
        String second = JsonPath.read(post1(o.bearer(), url, "").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.docNo");
        assertThat(second).isNotEqualTo(docNo);
        String period = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        String gstr1 = get1(o.bearer(), "/api/v1/gst/returns/gstr1/export?format=json&period=" + period + "&companyId=" + w.books().company()).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(gstr1).contains(second).contains("27AAAAA0000A1Z2");
        String itc = "/api/v1/gst/returns/itc?period=" + period + "&companyId=" + company2;
        assertThat(get1(o.bearer(), itc).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).doesNotContain(second);
        mvc.perform(post(TRANSFERS + "/" + id + "/receive").header("Authorization", o.bearer()).header("If-Match", "\"0\"")).andExpect(status().isOk()).andExpect(jsonPath("$.taxInvoiceNo").value(second));
        assertThat(get1(o.bearer(), itc).andReturn().getResponse().getContentAsString()).contains(second).contains("6.00");
        post1(o.bearer(), url + "/cancel", "{\"reason\":\"Too late\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TAXATION_TRANSFER_RECEIVED"));

        // Another business.
        SignedUp other = CrossTenantSupport.signUp(mvc, "indtti2", "items-terms");
        mvc.perform(get("/api/v1/stock-transfers/{id}/tax-invoice", id).header("Authorization", other.bearer())).andExpect(status().isNotFound());
        post1(other.bearer(), url, "").andExpect(status().isNotFound());
        post1(other.bearer(), url + "/cancel", "{\"reason\":\"Not mine\"}").andExpect(status().isNotFound());
    }

    @SuppressWarnings("unchecked")
    /** INV-22: stock that will not sell here is offered to the branch that sells it, else the warehouse; the transfer is made with the transfer API. */
    @Test
    void reallocationOffersExpiringAndNonMovingStockToWhoSellsItElseTheWarehouse() throws Exception {
        World w = world("indrealloc");
        SignedUp o = w.owner();
        String url = "/api/v1/stock-reallocation/suggestions";
        UUID para = w.paracetamol();
        UUID cet = w.cetirizine();
        UUID third = item(o, "Test Cough Syrup", true);
        // Outlet A: 100 of paracetamol expiring in 40 days that it does not sell; 20 cetirizine nobody sells; cough syrup that sells here.
        stock(o, w.outletA(), para, "A-PARA", 40, "100");
        stock(o, w.outletA(), cet, "A-CET", 400, "20");
        UUID cough = stock(o, w.outletA(), third, "A-COUGH", 20, "20");
        // Outlet B sells paracetamol: 90 packs in the window (3 a day) and holds 5.
        UUID bPara = stock(o, w.outletB(), para, "B-PARA", 400, "5");
        sale(o, w.outletB(), bPara, "90");
        sale(o, w.outletA(), cough, "90");

        String res = get1(o.bearer(), url).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.nonMovingDays").value(90)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(res, "$.items[?(@.itemName=='Test Paracetamol 500')].reason")).containsExactly("SHORT_EXPIRY");
        assertThat((List<String>) JsonPath.read(res, "$.items[?(@.itemName=='Test Paracetamol 500')].qty")).containsExactly("85");
        assertThat((List<String>) JsonPath.read(res, "$.items[?(@.itemName=='Test Paracetamol 500')].toBranchName")).containsExactly("Outlet B");
        assertThat((List<String>) JsonPath.read(res, "$.items[?(@.itemName=='Test Cetirizine 10')].reason")).containsExactly("NON_MOVING");
        assertThat((List<Boolean>) JsonPath.read(res, "$.items[?(@.itemName=='Test Cetirizine 10')].toWarehouse")).containsExactly(true);
        // The cough syrup sells here fast enough to use its expiring stock: not suggested.
        assertThat((List<String>) JsonPath.read(res, "$.items[?(@.itemName=='Test Cough Syrup')].qty")).isEmpty();

        get1(o.bearer(), url + "?reason=NON_MOVING").andExpect(jsonPath("$.items.length()").value(1));
        get1(o.bearer(), url + "?reason=NOPE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_REALLOCATION_REASON_INVALID"));
        get1(o.bearer(), url + "?fromBranchId=" + w.outletB()).andExpect(jsonPath("$.items.length()").value(0));
        // A manager sees only what sits at the branch they work at.
        get1(w.managerA(), url).andExpect(jsonPath("$.items.length()").value(2));
        get1(w.managerB(), url).andExpect(jsonPath("$.items.length()").value(0));
        get1(w.managerB(), url + "?fromBranchId=" + w.outletA()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_REALLOCATION_BRANCH_INVALID"));

        // One click makes the transfer with the transfer API; it takes the earliest expiry first and leaves the rest.
        String body = "{\"fromBranchId\":\"%s\",\"toBranchId\":\"%s\",\"notes\":\"Reallocation: short expiry\",\"lines\":[{\"itemId\":\"%s\",\"qty\":\"85\"}]}".formatted(w.outletA(), w.outletB(), para);
        post1(o.bearer(), TRANSFERS, body).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("IN_TRANSIT"));
        assertThat(onHand(o, w.outletA(), para)).startsWith("15");
        // Another business sees nothing; a billing operator may not look.
        World other = world("indrealloc2");
        get1(other.owner().bearer(), url).andExpect(jsonPath("$.items.length()").value(0));
        get1(staff(o, "BILLING_OPERATOR", w.outletA()), url).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
    }

    /** INV-13: dead and slow stock with its value; new stock and fast sellers are left out; branch scope, CSV, cross-tenant, permissions. */
    @SuppressWarnings("unchecked")
    @Test
    void deadAndSlowStockAreListedWithTheirValueAndNewOrFastStockIsNot() throws Exception {
        World w = world("indnm");
        SignedUp o = w.owner();
        String url = "/api/v1/stock/non-moving";
        UUID fast = item(o, "Test Fast Syrup", true);
        UUID fresh = item(o, "Test Fresh Drops", true);
        stock(o, w.outletA(), w.paracetamol(), "D-1", 300, "100");      // cost 30 each = 3000, never sold
        UUID sBatch = stock(o, w.outletA(), w.cetirizine(), "S-1", 300, "100");
        UUID fBatch = stock(o, w.outletA(), fast, "F-1", 300, "10");
        stock(o, w.outletA(), fresh, "N-1", 300, "50");                  // arrived today, never sold: not dead yet
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update batch set created_at = now() - interval '400 days' where batch_no in ('D-1', 'S-1', 'F-1')"));
        sale(o, w.outletA(), sBatch, "90");     // 1 a day over the 90-day window: 100 days of cover
        sale(o, w.outletA(), fBatch, "90");     // 10 units left at 1 a day: 10 days of cover

        String res = get1(o.bearer(), url).andExpect(status().isOk()).andExpect(jsonPath("$.deadDays").value(180)).andExpect(jsonPath("$.dead.rows").value(1))
                .andExpect(jsonPath("$.dead.value").value("3000.00")).andExpect(jsonPath("$.slow.rows").value(0)).andExpect(jsonPath("$.totalItems").value(1)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(res, "$.items[*].itemName")).containsExactly("Test Paracetamol 500");
        assertThat((String) JsonPath.read(res, "$.items[0].classification")).isEqualTo("DEAD");
        assertThat((String) JsonPath.read(res, "$.items[0].value")).isEqualTo("3000.00");
        // A tighter cover makes the 100-day seller slow; the 10-day seller never is.
        String slowRes = get1(o.bearer(), url + "?coverDays=60").andExpect(jsonPath("$.slow.rows").value(1)).andExpect(jsonPath("$.totalItems").value(2)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(slowRes, "$.items[?(@.classification=='SLOW')].itemName")).containsExactly("Test Cetirizine 10");
        assertThat((List<String>) JsonPath.read(slowRes, "$.items[?(@.classification=='SLOW')].daysOfCover")).containsExactly("100");
        get1(o.bearer(), url + "?coverDays=60&class=SLOW").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.dead.rows").value(1));
        get1(o.bearer(), url + "?q=cetiri&coverDays=60").andExpect(jsonPath("$.totalItems").value(1));
        get1(o.bearer(), url + "?class=NOPE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_NONMOVING_CLASS_INVALID"));
        get1(o.bearer(), url + "?deadDays=5").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_NONMOVING_THRESHOLD_INVALID"));
        get1(o.bearer(), url + "?q=a").andExpect(status().isBadRequest());
        // Branch scope.
        get1(w.managerA(), url).andExpect(jsonPath("$.totalItems").value(1));
        get1(w.managerB(), url).andExpect(jsonPath("$.totalItems").value(0));
        get1(w.managerB(), url + "?branchId=" + w.outletA()).andExpect(status().isNotFound());
        // CSV with the same filter.
        String csv = mvc.perform(get(url + "?coverDays=60").header("Authorization", o.bearer()).header("Accept", "text/csv")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("Medicine code").contains("Test Paracetamol 500").contains("DEAD").contains("Test Cetirizine 10");
        // Other businesses and the wrong roles.
        World other = world("indnm2");
        get1(other.owner().bearer(), url).andExpect(jsonPath("$.totalItems").value(0));
        get1(staff(o, "BILLING_OPERATOR", w.outletA()), url).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
    }

    /** ANX-02: ABC classes by consumed value or volume, the flow of each medicine and the flow card; filters, scope, CSV, cross-tenant, permissions. */
    @SuppressWarnings("unchecked")
    @Test
    void medicinesAreRankedAbcByWhatWasConsumedWithTheirFlow() throws Exception {
        World w = world("indabc");
        SignedUp o = w.owner();
        String url = "/api/v1/stock/fast-moving";
        UUID z = item(o, "Test Zinc", true);
        UUID x = w.paracetamol();
        UUID y = w.cetirizine();
        UUID bx = stock(o, w.outletA(), x, "X-1", 300, "100");
        UUID by = stock(o, w.outletA(), y, "Y-1", 300, "100");
        UUID bz = stock(o, w.outletA(), z, "Z-1", 300, "100");
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, occurred_at, created_at)
                values (?, ?, ?, ?, 100::numeric, 'PURCHASE', now() - interval '200 days', now())""", Uuids.v7(), o.tenantId(), w.outletA(), bx));
        sale(o, w.outletA(), bx, "80");
        sale(o, w.outletA(), by, "15");
        sale(o, w.outletA(), bz, "5");

        String res = get1(o.bearer(), url).andExpect(status().isOk()).andExpect(jsonPath("$.by").value("VALUE")).andExpect(jsonPath("$.aPercent").value(80))
                .andExpect(jsonPath("$.totalItems").value(3)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(res, "$.items[*].itemName")).containsExactly("Test Paracetamol 500", "Test Cetirizine 10", "Test Zinc");
        assertThat((List<String>) JsonPath.read(res, "$.items[*].abc")).containsExactly("A", "B", "C");
        assertThat((String) JsonPath.read(res, "$.items[0].soldValue")).isEqualTo("2400.00");
        assertThat((String) JsonPath.read(res, "$.items[0].share")).isEqualTo("80.0");
        assertThat((String) JsonPath.read(res, "$.items[1].cumulativeShare")).isEqualTo("95.0");
        // The flow of the first medicine: 100 bought long before the period, 80 sold in it.
        assertThat((String) JsonPath.read(res, "$.items[0].opening")).isEqualTo("100");
        assertThat((String) JsonPath.read(res, "$.items[0].out")).isEqualTo("80");
        assertThat((String) JsonPath.read(res, "$.items[0].closing")).isEqualTo("20");
        assertThat((String) JsonPath.read(res, "$.flow.openingValue")).isEqualTo("3000.00");
        assertThat((String) JsonPath.read(res, "$.flow.outValue")).isEqualTo("3000.00");
        assertThat((String) JsonPath.read(res, "$.flow.closingValue")).isEqualTo("0.00");
        assertThat((List<Integer>) JsonPath.read(res, "$.classes[*].items")).containsExactly(1, 1, 1);
        // Volume basis, class filter, search, a period with no sales.
        get1(o.bearer(), url + "?by=VOLUME&class=B").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].itemName").value("Test Cetirizine 10"));
        get1(o.bearer(), url + "?q=zinc").andExpect(jsonPath("$.totalItems").value(1));
        get1(o.bearer(), url + "?from=2020-01-01&to=2020-01-31").andExpect(jsonPath("$.totalItems").value(0));
        get1(o.bearer(), url + "?class=Q").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_ABC_CLASS_INVALID"));
        get1(o.bearer(), url + "?by=SIZE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_ABC_BASIS_INVALID"));
        get1(o.bearer(), url + "?from=2026-12-30&to=2026-12-01").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_ABC_PERIOD_INVALID"));
        get1(o.bearer(), url + "?q=a").andExpect(status().isBadRequest());
        // Branch scope.
        get1(w.managerA(), url).andExpect(jsonPath("$.totalItems").value(3));
        get1(w.managerB(), url).andExpect(jsonPath("$.totalItems").value(0));
        get1(w.managerB(), url + "?branchId=" + w.outletA()).andExpect(status().isNotFound());
        // CSV.
        String csv = mvc.perform(get(url).header("Authorization", o.bearer()).header("Accept", "text/csv")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("Cumulative %").contains("Test Paracetamol 500").contains("Test Zinc");
        // Other businesses and the wrong roles.
        World other = world("indabc2");
        get1(other.owner().bearer(), url).andExpect(jsonPath("$.totalItems").value(0));
        get1(staff(o, "BILLING_OPERATOR", w.outletA()), url).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
    }

    /** INV-16: stock aged by inward date and by expiry bucket, value at cost, branch scope, CSV, cross-tenant, permissions. */
    @SuppressWarnings("unchecked")
    @Test
    void stockIsAgedByInwardDateAndByExpiryBucket() throws Exception {
        World w = world("indage");
        SignedUp o = w.owner();
        String url = "/api/v1/stock/aging";
        UUID para = w.paracetamol();
        UUID cet = w.cetirizine();
        stock(o, w.outletA(), para, "OLD-1", 400, "10");     // 300 each: expires in 400 days
        stock(o, w.outletA(), para, "NEW-1", 20, "5");       // expires in 20 days
        stock(o, w.outletA(), cet, "EXP-1", -5, "4");        // expired 5 days ago
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update batch set created_at = now() - interval '100 days' where batch_no = 'OLD-1'"));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update batch set created_at = now() - interval '400 days' where batch_no = 'EXP-1'"));

        // By inward date: NEW-1 is new (0 to 30 days), OLD-1 is 100 days (91 to 180), EXP-1 is 400 days (over 365).
        String res = get1(o.bearer(), url).andExpect(status().isOk()).andExpect(jsonPath("$.basis").value("INWARD")).andExpect(jsonPath("$.totalItems").value(2)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(res, "$.buckets[*].label")).containsExactly("0 to 30 days", "31 to 60 days", "61 to 90 days", "91 to 180 days", "181 to 365 days", "Over 365 days");
        assertThat((List<String>) JsonPath.read(res, "$.buckets[*].value")).containsExactly("150.00", "0.00", "0.00", "300.00", "0.00", "120.00");
        assertThat((List<String>) JsonPath.read(res, "$.items[*].itemName")).containsExactly("Test Paracetamol 500", "Test Cetirizine 10");
        assertThat((String) JsonPath.read(res, "$.items[0].value")).isEqualTo("450.00");
        assertThat((List<Integer>) JsonPath.read(res, "$.items[0].cells[*].index")).containsExactly(0, 3);
        // By expiry: EXP-1 expired, NEW-1 within 30 days, OLD-1 beyond 180.
        String ex = get1(o.bearer(), url + "?basis=EXPIRY").andExpect(jsonPath("$.basis").value("EXPIRY")).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(ex, "$.buckets[*].label")).containsExactly("Expired", "Within 30 days", "31 to 60 days", "61 to 90 days", "91 to 180 days", "Beyond 180 days");
        assertThat((List<String>) JsonPath.read(ex, "$.buckets[*].value")).containsExactly("120.00", "150.00", "0.00", "0.00", "0.00", "300.00");
        assertThat((List<Integer>) JsonPath.read(ex, "$.buckets[*].batches")).containsExactly(1, 1, 0, 0, 0, 1);
        get1(o.bearer(), url + "?q=cetiri&basis=EXPIRY").andExpect(jsonPath("$.totalItems").value(1));
        get1(o.bearer(), url + "?basis=SIZE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_AGING_BASIS_INVALID"));
        get1(o.bearer(), url + "?q=a").andExpect(status().isBadRequest());
        // Branch scope.
        get1(w.managerA(), url).andExpect(jsonPath("$.totalItems").value(2));
        get1(w.managerB(), url).andExpect(jsonPath("$.totalItems").value(0));
        get1(w.managerB(), url + "?branchId=" + w.outletA()).andExpect(status().isNotFound());
        // CSV.
        String csv = mvc.perform(get(url + "?basis=EXPIRY").header("Authorization", o.bearer()).header("Accept", "text/csv")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("Expired (value)").contains("Test Paracetamol 500").contains("Test Cetirizine 10");
        // Other businesses and the wrong roles.
        World other = world("indage2");
        get1(other.owner().bearer(), url).andExpect(jsonPath("$.totalItems").value(0));
        get1(staff(o, "BILLING_OPERATOR", w.outletA()), url).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
    }

    private void sale(SignedUp who, UUID branch, UUID batch, String qty) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, occurred_at, created_at)
                values (?, ?, ?, ?, -?::numeric, 'SALE', now() - interval '5 days', now())""", Uuids.v7(), who.tenantId(), branch, batch, qty));
    }

    @Test
    void minMaxSuggestionsAreWhatTheOutletLacksLessWhatItAlreadyAsked() throws Exception {
        World w = world("indmm");
        SignedUp o = w.owner();
        levels(o, w.outletA(), w.paracetamol(), "10", "50");
        levels(o, w.outletA(), w.cetirizine(), "10", "40");
        stock(o, w.outletA(), w.paracetamol(), "A-1", 100, "4");
        stock(o, w.outletA(), w.cetirizine(), "A-2", 100, "30"); // above its minimum: not suggested
        get1(w.managerA(), BASE + "/suggestions").andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Test Paracetamol 500")).andExpect(jsonPath("$.items[0].qty").value("46"))
                .andExpect(jsonPath("$.items[0].onHand").value("4"));
        // Asking for some already open lowers the suggestion; asking for it all removes it.
        raise(w.managerA(), w.outletA(), il(w.paracetamol(), "20"));
        get1(w.managerA(), BASE + "/suggestions").andExpect(jsonPath("$.items[0].qty").value("26")).andExpect(jsonPath("$.items[0].alreadyAsked").value("20"));
        post1(w.managerA(), BASE, "{\"branchId\":\"%s\",\"source\":\"MIN_MAX\",\"lines\":[%s]}".formatted(w.outletA(), il(w.paracetamol(), "26")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.source").value("MIN_MAX"));
        get1(w.managerA(), BASE + "/suggestions").andExpect(jsonPath("$.items.length()").value(0));
        get1(w.managerB(), BASE + "/suggestions?branchId=" + w.outletA()).andExpect(status().isBadRequest());
    }

    @Test
    void anotherBusinessAndTheWrongRolesSeeNothingAndNobodyElseCanChangeAnything() throws Exception {
        World w = world("indxt");
        World other = world("indxt2");
        String id = raise(w.managerA(), w.outletA(), il(w.paracetamol(), "10"));
        submit(w.managerA(), id);
        get1(other.owner().bearer(), BASE + "/" + id).andExpect(status().isNotFound());
        get1(other.owner().bearer(), BASE).andExpect(jsonPath("$.totalItems").value(0));
        get1(other.owner().bearer(), BASE + "/consolidation").andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(post(BASE + "/" + id + "/cancel").header("Authorization", other.owner().bearer()).header("If-Match", "\"1\"").contentType(JSON)
                .content("{\"reason\":\"Not yours\"}")).andExpect(status().isNotFound());
        UUID foreignItem = w.paracetamol();
        post1(other.managerA(), BASE, indent(other.outletA(), null, il(foreignItem, "1"))).andExpect(status().isNotFound());
        // Another outlet's manager cannot change this outlet's indent.
        mvc.perform(post(BASE + "/" + id + "/cancel").header("Authorization", w.managerB()).header("If-Match", "\"1\"").contentType(JSON)
                .content("{\"reason\":\"Not mine\"}")).andExpect(status().isNotFound());
        String operator = staff(w.owner(), "BILLING_OPERATOR", w.outletA());
        get1(operator, BASE).andExpect(status().isForbidden());
        post1(operator, BASE, indent(w.outletA(), null, il(w.paracetamol(), "1"))).andExpect(status().isForbidden());
        get1(operator, TRANSFERS).andExpect(status().isForbidden());
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(TRANSFERS)).andExpect(status().isUnauthorized());
        get1(other.owner().bearer(), TRANSFERS).andExpect(jsonPath("$.totalItems").value(0));
    }

    private static String send(String indent, UUID from, String lineId, String qty) {
        return "{\"indentId\":\"%s\",\"fromBranchId\":\"%s\",\"lines\":[{\"lineId\":\"%s\",\"qty\":\"%s\"}]}".formatted(indent, from, lineId, qty);
    }

    private long count(SignedUp who, String sql) {
        Number n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Number.class));
        return n == null ? 0 : n.longValue();
    }

    // ---------------------------------------------------------------- fixtures
    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String line(UUID item, String qty, String rate) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\",\"rate\":\"%s\"}".formatted(item, qty, rate);
    }

    private static String body(UUID supplier, String branch, String expected, String notes, String... lines) {
        StringBuilder sb = new StringBuilder("{\"supplierId\":\"").append(supplier).append('"');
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

    private String createOrder(SignedUp who, UUID supplier, String... lines) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(body(supplier, null, null, null, lines)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private int auditCount(SignedUp who) {
        return jdbcCount(who, "select count(*) from audit_log where entity_type = 'PURCHASE_ORDER'");
    }

    private Integer jdbcCount(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private void assertRejected(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** The owner sets the series up through the real endpoint (PLT-05), like a pharmacy would. */
    private String series(SignedUp owner, UUID branch, UUID fy, String docType, String prefix) throws Exception {
        String res = call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":4}"
                        .formatted(branch, docType, fy, prefix)), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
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

    private UUID branch(SignedUp who, UUID company, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), company, name, code));
        return id;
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

    /** A staff account with the role, working at the given branches (none: at no branch). Returns its bearer. */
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
