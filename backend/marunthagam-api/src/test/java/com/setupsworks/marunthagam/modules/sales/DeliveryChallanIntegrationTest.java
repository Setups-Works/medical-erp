package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import com.setupsworks.marunthagam.modules.sales.api.DispatchCounts;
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
 * Delivery challans and dispatch (/sales/challans, /wholesale/dispatch: DOC-01, WHS-05, WHS-20) on PostgreSQL 17: pack a
 * confirmed order (partly, then the rest), the quantity left on the order, dispatch with a transporter, the L.R. number
 * added later, delivery with who received it, cancel, versions, idempotency, the database CHECKs, audit, the dashboard's
 * dispatch counts and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.sales.challan.max-lines=3"
})
@AutoConfigureMockMvc
class DeliveryChallanIntegrationTest {

    private static final String BASE = "/api/v1/delivery-challans";
    private static final String TRACK = BASE + "/tracking";
    private static final String ORDERS = "/api/v1/sales-orders";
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
    DispatchCounts dispatchCounts;

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    /** A signed-up business with both series, a customer and two medicines, and one confirmed order (10 + 2 free, 5). */
    private record World(SignedUp owner, Books books, UUID customer, UUID amox, UUID cetri, String orderId,
            String amoxLineId, String cetriLineId) {
    }

    private World world(String slug) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, slug, "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO", "SO");
        series(owner, books.branch(), books.fy(), "DC", "DC");
        UUID customer = party(owner, "CUSTOMER", "Alpha Retail", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        String orderId = createOrderWith(owner, customer, "{\"itemId\":\"%s\",\"qty\":\"10\",\"freeQty\":\"2\",\"rate\":\"5\"}".formatted(amox),
                "{\"itemId\":\"%s\",\"qty\":\"5\",\"rate\":\"8\"}".formatted(cetri));
        confirmOrder(owner, orderId).andExpect(status().isOk());
        String amoxLine = jdbcString(owner, "select id::text from sales_order_line where order_id = '" + orderId + "' and line_no = 1");
        String cetriLine = jdbcString(owner, "select id::text from sales_order_line where order_id = '" + orderId + "' and line_no = 2");
        return new World(owner, books, customer, amox, cetri, orderId, amoxLine, cetriLine);
    }

    private String createOrderWith(SignedUp who, UUID customer, String... lines) throws Exception {
        String res = call(post(ORDERS).contentType(JSON).content("{\"customerId\":\"%s\",\"source\":\"PHONE\",\"lines\":[%s]}"
                .formatted(customer, String.join(",", lines))), who).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private String jdbcString(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, String.class));
    }

    private static String cline(String orderLineId, String qty, String free) {
        return "{\"orderLineId\":\"%s\",\"qty\":\"%s\"%s}".formatted(orderLineId, qty,
                free == null ? "" : ",\"freeQty\":\"" + free + "\"");
    }

    private static String cbody(String orderId, int parcels, String notes, String... lines) {
        return "{\"orderId\":\"%s\",\"parcels\":%d%s,\"lines\":[%s]}".formatted(orderId, parcels,
                notes == null ? "" : ",\"notes\":\"" + notes + "\"", String.join(",", lines));
    }

    private String pack(World w, String... lines) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 2, null, lines)), w.owner())
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private ResultActions act(SignedUp who, String id, String action, long version, String body) throws Exception {
        return call(post(BASE + "/" + id + "/" + action).contentType(JSON).header("If-Match", "\"" + version + "\"")
                .content(body), who);
    }

    private int auditCount(SignedUp who, String entity) {
        return jdbcCount(who, "select count(*) from audit_log where entity_type = '" + entity + "'");
    }

    @Test
    void packPartlyThenTheRestWithNumbersQuantitiesLeftAndAudit() throws Exception {
        World w = world("dc-main");
        SignedUp owner = w.owner();
        // Nothing is packed yet: everything is left.
        call(get(BASE + "/pending/" + w.orderId()), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.lines[0].ordered").value("10.000")).andExpect(jsonPath("$.lines[0].left").value("10.000"))
                .andExpect(jsonPath("$.lines[0].leftFree").value("2.000")).andExpect(jsonPath("$.lines[1].left").value("5.000"));

        String first = call(post(BASE).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString())
                .content(cbody(w.orderId(), 3, "Fragile", cline(w.amoxLineId(), "6", "1"))), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.matchesPattern("DC/\\d\\d-\\d\\d/00001")))
                .andExpect(jsonPath("$.status").value("PACKED")).andExpect(jsonPath("$.parcels").value(3))
                .andExpect(jsonPath("$.notes").value("Fragile")).andExpect(jsonPath("$.customer.name").value("Alpha Retail"))
                .andExpect(jsonPath("$.orderNo").value(org.hamcrest.Matchers.startsWith("SO/")))
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].qty").value("6.000"))
                .andExpect(jsonPath("$.lines[0].freeQty").value("1.000")).andExpect(jsonPath("$.packedAt").exists())
                .andExpect(jsonPath("$.dispatchedAt").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.id");

        // What is left drops by what was packed; the rest of the order makes a second challan.
        call(get(BASE + "/pending/" + w.orderId()), owner).andExpect(jsonPath("$.lines[0].packed").value("6.000"))
                .andExpect(jsonPath("$.lines[0].left").value("4.000")).andExpect(jsonPath("$.lines[0].leftFree").value("1.000"));
        String secondId = pack(w, cline(w.amoxLineId(), "4", "1"), cline(w.cetriLineId(), "5", null));
        call(get(BASE + "/" + secondId), owner).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("/00002")));
        // Everything is packed: one more of anything is over the order.
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, cline(w.amoxLineId(), "0.001", null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_QTY_EXCEEDS_ORDER"));

        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].id").value(secondId))
                .andExpect(jsonPath("$.items[0].customerName").value("Alpha Retail")).andExpect(jsonPath("$.items[0].lineCount").value(2))
                .andExpect(jsonPath("$.items[1].id").value(firstId)).andExpect(jsonPath("$.items[1].parcels").value(3));
        call(get(BASE + "?status=PACKED"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=dispatched"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=alpha"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=00002"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?orderId=" + w.orderId()), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?orderId=" + UUID.randomUUID()), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?customerId=" + w.customer()), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?branchId=" + w.books().branch()), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?size=1&page=1"), owner).andExpect(jsonPath("$.items[0].id").value(firstId));
        call(get(BASE + "?q=b"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_SEARCH_TOO_SHORT"));
        call(get(BASE + "?status=LOST"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_STATUS_INVALID"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_DATE_RANGE_INVALID"));
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_NOT_FOUND"));
        call(get(BASE + "/options"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.branches[0].code").value("MAIN"))
                .andExpect(jsonPath("$.maxLines").value(3)).andExpect(jsonPath("$.maxParcels").value(999))
                .andExpect(jsonPath("$.statuses[*]").value(org.hamcrest.Matchers.contains("PACKED", "DISPATCHED", "DELIVERED", "CANCELLED")));

        assertThat(auditCount(owner, "DELIVERY_CHALLAN")).isEqualTo(2);
        assertThat(jdbcCount(owner, "select count(distinct doc_no) from delivery_challan")).isEqualTo(2);
    }

    @Test
    void everyFieldRuleIsEnforced() throws Exception {
        World w = world("dc-rules");
        SignedUp owner = w.owner();
        String ok = cline(w.amoxLineId(), "1", null);
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 0, null, ok)), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1000, null, ok)), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null)), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, cline(w.amoxLineId(), "0", null))), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, cline(w.amoxLineId(), "1.2345", null))), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, "x".repeat(501), ok)), owner).andExpect(status().isBadRequest());
        // Over the order, over the free quantity, the same line twice, a line of no order, too many lines.
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, cline(w.amoxLineId(), "10.001", null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_QTY_EXCEEDS_ORDER"))
                .andExpect(jsonPath("$.field").value("lines[0].qty"));
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, cline(w.amoxLineId(), "1", "2.5"))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.field").value("lines[0].freeQty"));
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, ok, ok)), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_DUPLICATE_LINE"));
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, cline(UUID.randomUUID().toString(), "1", null))), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_LINE_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, ok, ok, ok, ok)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_TOO_MANY_LINES"));
        call(post(BASE).contentType(JSON).content(cbody(UUID.randomUUID().toString(), 1, null, ok)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
        // A draft and a cancelled order can't be packed.
        String draft = createOrderWith(owner, w.customer(), "{\"itemId\":\"%s\",\"qty\":\"1\",\"rate\":\"1\"}".formatted(w.amox()));
        String draftLine = jdbcString(owner, "select id::text from sales_order_line where order_id = '" + draft + "'");
        call(post(BASE).contentType(JSON).content(cbody(draft, 1, null, cline(draftLine, "1", null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_ORDER_NOT_CONFIRMED"));
        // None of the refusals left a challan or used a number.
        assertThat(jdbcCount(owner, "select count(*) from delivery_challan")).isEqualTo(0);
        String id = pack(w, ok);
        call(get(BASE + "/" + id), owner).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("/00001")));

        // The database repeats the rules.
        UUID cid = UUID.fromString(id);
        assertRejected(owner, "update delivery_challan set parcels = 0 where id = ?", cid);
        assertRejected(owner, "update delivery_challan set status = 'LOST' where id = ?", cid);
        assertRejected(owner, "update delivery_challan set status = 'DISPATCHED' where id = ?", cid); // no dispatched_at
        assertRejected(owner, "update delivery_challan set vehicle_no = 'a' where id = ?", cid);
        assertRejected(owner, "update delivery_challan set lr_date = doc_date - 1 where id = ?", cid);
        assertRejected(owner, "update delivery_challan set status = 'CANCELLED' where id = ?", cid); // no reason
        assertRejected(owner, "update delivery_challan_line set qty = 0 where challan_id = ?", cid);
        assertRejected(owner, "update delivery_challan_line set free_qty = -1 where challan_id = ?", cid);
    }

    @Test
    void dispatchLrAndDeliveryFollowTheStatusMachineUnderIfMatch() throws Exception {
        World w = world("dc-flow");
        SignedUp owner = w.owner();
        UUID lorry = transporter(owner, "Sample Carriers", true);
        UUID gone = transporter(owner, "Closed Carriers", false);
        String id = pack(w, cline(w.amoxLineId(), "2", null));

        mvc.perform(post(BASE + "/" + id + "/dispatch").contentType(JSON).content("{}").header("Authorization", owner.bearer()))
                .andExpect(status().isPreconditionRequired());
        act(owner, id, "dispatch", 9, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        // Bad vehicle, an L.R. date with no L.R. number, a date before the challan, an inactive or unknown transporter.
        act(owner, id, "dispatch", 0, "{\"vehicleNo\":\"!!\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_VEHICLE_INVALID"));
        act(owner, id, "dispatch", 0, "{\"lrDate\":\"%s\"}".formatted(LocalDate.now(clock))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_LR_INVALID"));
        act(owner, id, "dispatch", 0, "{\"lrNo\":\"L1\",\"lrDate\":\"%s\"}".formatted(LocalDate.now(clock).minusDays(1)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_LR_DATE_INVALID"));
        act(owner, id, "dispatch", 0, "{\"transporterId\":\"%s\"}".formatted(gone)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_TRANSPORTER_INVALID"));
        act(owner, id, "dispatch", 0, "{\"transporterId\":\"%s\"}".formatted(UUID.randomUUID())).andExpect(status().isUnprocessableEntity());
        // Delivery and the L.R. update wait for dispatch.
        act(owner, id, "deliver", 0, "{\"receivedBy\":\"Ravi\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_NOT_DISPATCHED"));
        act(owner, id, "lr", 0, "{\"lrNo\":\"L1\"}").andExpect(status().isConflict());

        act(owner, id, "dispatch", 0, "{\"transporterId\":\"%s\",\"vehicleNo\":\"tn 09  ab 1234\"}".formatted(lorry))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("DISPATCHED")).andExpect(jsonPath("$.transporterName").value("Sample Carriers"))
                .andExpect(jsonPath("$.vehicleNo").value("TN 09 AB 1234")).andExpect(jsonPath("$.dispatchedAt").exists())
                .andExpect(jsonPath("$.lrNo").doesNotExist());
        act(owner, id, "dispatch", 1, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_NOT_PACKED"));
        act(owner, id, "cancel", 1, "{\"reason\":\"Too late\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_NOT_CANCELLABLE"));
        // The L.R. number arrives later; it can be corrected.
        act(owner, id, "lr", 1, "{\"lrNo\":\"  \"}").andExpect(status().isBadRequest());
        act(owner, id, "lr", 1, "{\"lrNo\":\"LR-100\",\"lrDate\":\"%s\"}".formatted(LocalDate.now(clock)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lrNo").value("LR-100")).andExpect(header().string("ETag", "\"2\""));
        act(owner, id, "lr", 2, "{\"lrNo\":\"LR-101\"}").andExpect(status().isOk()).andExpect(jsonPath("$.lrDate").doesNotExist());
        call(get(BASE + "?q=lr-101"), owner).andExpect(jsonPath("$.totalItems").value(1));

        act(owner, id, "deliver", 3, "{\"receivedBy\":\"   \"}").andExpect(status().isBadRequest());
        act(owner, id, "deliver", 3, "{\"receivedBy\":\"Ravi, store keeper\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED")).andExpect(jsonPath("$.receivedBy").value("Ravi, store keeper"))
                .andExpect(jsonPath("$.deliveredAt").exists());
        act(owner, id, "deliver", 4, "{\"receivedBy\":\"Again\"}").andExpect(status().isConflict());
        act(owner, id, "lr", 4, "{\"lrNo\":\"LR-9\"}").andExpect(status().isConflict());

        // create + dispatch + lr + lr + deliver
        assertThat(auditCount(owner, "DELIVERY_CHALLAN")).isEqualTo(5);
    }

    @Test
    void cancellingAPackedChallanGivesItsQuantityBackToTheOrder() throws Exception {
        World w = world("dc-cancel");
        SignedUp owner = w.owner();
        String id = pack(w, cline(w.amoxLineId(), "10", "2"));
        call(post(BASE).contentType(JSON).content(cbody(w.orderId(), 1, null, cline(w.amoxLineId(), "1", null))), owner)
                .andExpect(status().isUnprocessableEntity());
        act(owner, id, "cancel", 0, "{\"reason\":\"   \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_REASON_INVALID"));
        act(owner, id, "cancel", 0, "{\"reason\":\"Customer postponed\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.cancelReason").value("Customer postponed"));
        act(owner, id, "cancel", 1, "{\"reason\":\"Again\"}").andExpect(status().isConflict());
        call(get(BASE + "/pending/" + w.orderId()), owner).andExpect(jsonPath("$.lines[0].left").value("10.000"))
                .andExpect(jsonPath("$.lines[0].leftFree").value("2.000"));
        pack(w, cline(w.amoxLineId(), "10", "2"));
        assertThat(auditCount(owner, "DELIVERY_CHALLAN")).isEqualTo(3);
    }

    @Test
    void idempotencyKeyReturnsTheFirstChallanAndAnotherOrderIsAMismatch() throws Exception {
        World w = world("dc-idem");
        SignedUp owner = w.owner();
        String other = createOrderWith(owner, w.customer(), "{\"itemId\":\"%s\",\"qty\":\"5\",\"rate\":\"1\"}".formatted(w.amox()));
        confirmOrder(owner, other).andExpect(status().isOk());
        String otherLine = jdbcString(owner, "select id::text from sales_order_line where order_id = '" + other + "'");
        String key = UUID.randomUUID().toString();
        String json = cbody(w.orderId(), 1, null, cline(w.amoxLineId(), "1", null));
        String created = call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value((String) JsonPath.read(created, "$.id")));
        assertThat(jdbcCount(owner, "select count(*) from delivery_challan")).isEqualTo(1);
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(cbody(other, 1, null, cline(otherLine, "1", null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
    }

    @Test
    void theDashboardSeesEveryStageInOrderWithZeros() throws Exception {
        World w = world("dc-dash");
        SignedUp owner = w.owner();
        LocalDate today = LocalDate.now(clock);
        assertThat(dispatchFor(owner, today)).extracting("code", "count").containsExactly(
                org.assertj.core.groups.Tuple.tuple("TO_DISPATCH", 0L), org.assertj.core.groups.Tuple.tuple("DISPATCHED", 0L),
                org.assertj.core.groups.Tuple.tuple("DELIVERED", 0L));
        String a = pack(w, cline(w.amoxLineId(), "1", null));
        String b = pack(w, cline(w.amoxLineId(), "2", null));
        pack(w, cline(w.amoxLineId(), "3", null));
        act(owner, a, "dispatch", 0, "{}").andExpect(status().isOk());
        act(owner, b, "dispatch", 0, "{}").andExpect(status().isOk());
        act(owner, b, "deliver", 1, "{\"receivedBy\":\"Ravi\"}").andExpect(status().isOk());
        // One still packed, two left today, one of them arrived today. Counted in India time, so use its today.
        LocalDate indiaToday = LocalDate.now(clock.withZone(java.time.ZoneId.of("Asia/Kolkata")));
        assertThat(dispatchFor(owner, indiaToday)).extracting("label", "count").containsExactly(
                org.assertj.core.groups.Tuple.tuple("To dispatch", 1L), org.assertj.core.groups.Tuple.tuple("Dispatched today", 2L),
                org.assertj.core.groups.Tuple.tuple("Delivered today", 1L));
        // A day with nothing moving shows only what is still waiting.
        assertThat(dispatchFor(owner, indiaToday.plusDays(3))).extracting("count").containsExactly(1L, 0L, 0L);
    }

    @Test
    void routesTripsAndSchemeClaimsAreKeptPerBusiness() throws Exception {
        String planning = "/api/v1/wholesale-planning";
        World w = world("dc-plan");
        SignedUp owner = w.owner();
        SignedUp other = CrossTenantSupport.signUp(mvc, "dc-plan-b", "items-terms");
        call(post("/api/v1/document-masters/routes").contentType(JSON).content("{\"name\":\"North\"}"), owner).andExpect(status().isCreated());
        String route = jdbcString(owner, "select id::text from sales_route where name = 'North'");
        // Days are written anew each time; the customer moves on and off the route.
        call(put(planning + "/routes/" + route + "/days").contentType(JSON).content("{\"days\":[1,3]}"), owner).andExpect(status().isOk());
        call(put(planning + "/routes/" + route + "/days").contentType(JSON).content("{\"days\":[5,3,3]}"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].days[0]").value(3)).andExpect(jsonPath("$[0].days[1]").value(5)).andExpect(jsonPath("$[0].days.length()").value(2));
        call(put(planning + "/routes/" + route + "/days").contentType(JSON).content("{\"days\":[8]}"), owner).andExpect(status().isBadRequest());
        String member = planning + "/routes/" + route + "/retailers/" + w.customer();
        call(put(member), owner).andExpect(status().isOk());
        call(put(member), owner).andExpect(status().isOk()).andExpect(jsonPath("$[0].retailers[0].name").value("Alpha Retail"));
        call(put(member), other).andExpect(status().isNotFound());
        call(delete(member), owner).andExpect(status().isOk()).andExpect(jsonPath("$[0].retailers").isEmpty());
        assertThat(jdbcString(owner, "select version::text from customer_sales_setup where party_id = '" + w.customer() + "'")).isEqualTo("2");

        String challan = pack(w, cline(w.amoxLineId(), "6", "1"), cline(w.cetriLineId(), "3", null));
        call(get(planning + "/trips"), owner).andExpect(jsonPath("$.waiting[0].id").value(challan));
        String trip = "{\"id\":\"%s\",\"date\":\"2026-12-31\",\"routeId\":\"" + route + "\",\"vehicleNo\":\" TN 01 \",\"driver\":\"Sample\",\"challanIds\":[\"" + challan + "\"]}";
        String id = UUID.randomUUID().toString();
        for (int i = 0; i < 2; i++) { // sent twice, planned once
            call(post(planning + "/trips").contentType(JSON).content(trip.formatted(id)), owner).andExpect(status().isOk())
                    .andExpect(jsonPath("$.trips.length()").value(1)).andExpect(jsonPath("$.waiting").isEmpty())
                    .andExpect(jsonPath("$.trips[0].status").value("PLANNED")).andExpect(jsonPath("$.trips[0].vehicleNo").value("TN 01"))
                    .andExpect(jsonPath("$.trips[0].routeName").value("North")).andExpect(jsonPath("$.trips[0].challans[0].id").value(challan))
                    .andExpect(jsonPath("$.trips[0].pickList[0].itemName").value("Amoxicillin 250")).andExpect(jsonPath("$.trips[0].pickList[0].qty").value("7"));
        }
        // A challan is on one trip only, and the refused trip leaves nothing behind.
        call(post(planning + "/trips").contentType(JSON).content(trip.formatted(UUID.randomUUID())), owner).andExpect(status().isBadRequest());
        assertThat(auditCount(owner, "DELIVERY_TRIP")).isEqualTo(1);
        call(post(planning + "/trips/" + id + "/cancel"), other).andExpect(status().isOk()).andExpect(jsonPath("$.trips").isEmpty());
        call(post(planning + "/trips/" + id + "/cancel"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.trips[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.trips[0].challans").isEmpty()).andExpect(jsonPath("$.waiting[0].id").value(challan));

        UUID maker = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into manufacturer (id, tenant_id, name, created_at, updated_at) values (?, ?, 'Sample Labs', now(), now())", maker, owner.tenantId()));
        String claims = planning + "/scheme-claims";
        String claim = "{\"id\":\"%s\",\"manufacturerId\":\"" + maker + "\",\"from\":\"2026-04-01\",\"to\":\"%s\",\"claimed\":100.5}";
        String claimId = UUID.randomUUID().toString();
        for (int i = 0; i < 2; i++) {
            call(post(claims).contentType(JSON).content(claim.formatted(claimId, "2026-04-30")), owner).andExpect(status().isOk())
                    .andExpect(jsonPath("$.claims.length()").value(1)).andExpect(jsonPath("$.claims[0].status").value("SUBMITTED"))
                    .andExpect(jsonPath("$.claims[0].received").doesNotExist()).andExpect(jsonPath("$.claims[0].difference").value("100.50"));
        }
        call(post(claims).contentType(JSON).content(claim.formatted(UUID.randomUUID(), "2026-05-31")), owner).andExpect(status().isBadRequest());
        call(post(claims).contentType(JSON).content(claim.formatted(UUID.randomUUID(), "2026-04-30")), other).andExpect(status().isBadRequest());
        String settle = claims + "/" + claimId + "/settle";
        call(post(settle).contentType(JSON).content("{\"received\":80,\"reference\":\"CN 1\"}"), other).andExpect(status().isNotFound());
        for (String received : new String[] { "80", "90" }) { // a settled claim is not changed
            call(post(settle).contentType(JSON).content("{\"received\":" + received + ",\"reference\":\"CN 1\"}"), owner).andExpect(status().isOk())
                    .andExpect(jsonPath("$.claims[0].status").value("SETTLED")).andExpect(jsonPath("$.claims[0].received").value("80.00"))
                    .andExpect(jsonPath("$.claims[0].difference").value("20.50")).andExpect(jsonPath("$.claims[0].manufacturerName").value("Sample Labs"));
        }
    }

    private List<DashboardCount> dispatchFor(SignedUp who, LocalDate day) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> dispatchCounts.byStage(who.tenantId(), day));
    }

    @Test
    void casesHoldTheLinesWithinTheirQuantityAndThePodRegisterFollowsDelivery() throws Exception {
        World w = world("dc-cases");
        SignedUp owner = w.owner();
        // Amoxicillin 6 + 1 free, cetirizine 3: two lines.
        String id = pack(w, cline(w.amoxLineId(), "6", "1"), cline(w.cetriLineId(), "3", null));
        String ok = "{\"cases\":[{\"weightKg\":\"4.250\",\"note\":\"Cold chain\",\"lines\":[{\"lineNo\":1,\"qty\":\"5\"}]},{\"lines\":[{\"lineNo\":1,\"qty\":\"2\"},{\"lineNo\":2,\"qty\":\"2\"}]}]}";
        // Rules first.
        call(put(BASE + "/" + id + "/parcels").contentType(JSON).content(ok), owner).andExpect(status().isPreconditionRequired());
        putCases(owner, id, 5, ok).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putCases(owner, id, 0, "{\"cases\":[]}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_PARCEL_COUNT_INVALID"));
        putCases(owner, id, 0, "{\"cases\":[{\"lines\":[]}]}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_PARCEL_EMPTY"));
        putCases(owner, id, 0, "{\"cases\":[{\"lines\":[{\"lineNo\":9,\"qty\":\"1\"}]}]}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_PARCEL_LINE_INVALID"));
        putCases(owner, id, 0, "{\"cases\":[{\"lines\":[{\"lineNo\":1,\"qty\":\"1\"},{\"lineNo\":1,\"qty\":\"1\"}]}]}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_PARCEL_LINE_DUPLICATE"));
        putCases(owner, id, 0, "{\"cases\":[{\"lines\":[{\"lineNo\":1,\"qty\":\"0\"}]}]}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_PARCEL_QTY_INVALID"));
        putCases(owner, id, 0, "{\"cases\":[{\"weightKg\":\"-1\",\"lines\":[{\"lineNo\":1,\"qty\":\"1\"}]}]}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_PARCEL_WEIGHT_INVALID"));
        // 5 + 3 of line 1 passes its 7 (6 + 1 free).
        putCases(owner, id, 0, "{\"cases\":[{\"lines\":[{\"lineNo\":1,\"qty\":\"5\"}]},{\"lines\":[{\"lineNo\":1,\"qty\":\"3\"}]}]}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_PARCEL_QTY_EXCEEDED"));
        // Set: two cases, the challan's parcel count follows, ETag moves, 1 piece of cetirizine is not in a case.
        putCases(owner, id, 0, ok).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.parcels").value(2)).andExpect(jsonPath("$.cases.length()").value(2))
                .andExpect(jsonPath("$.cases[0].caseNo").value(1)).andExpect(jsonPath("$.cases[0].weightKg").value("4.250")).andExpect(jsonPath("$.cases[0].lines[0].qty").value("5.000"))
                .andExpect(jsonPath("$.cases[1].lines.length()").value(2)).andExpect(jsonPath("$.unassigned.length()").value(1)).andExpect(jsonPath("$.unassigned[0].lineNo").value(2)).andExpect(jsonPath("$.unassigned[0].qty").value("1.000"));
        call(get(BASE + "/" + id + "/parcels"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.cases[0].note").value("Cold chain")).andExpect(jsonPath("$.orderNo").exists());
        call(get(BASE + "/" + id), owner).andExpect(jsonPath("$.parcels").value(2));
        assertThat(auditCount(owner, "DELIVERY_CHALLAN")).isGreaterThan(1);
        // Replacing, not adding.
        putCases(owner, id, 1, "{\"cases\":[{\"lines\":[{\"lineNo\":1,\"qty\":\"7\"}]}]}").andExpect(status().isOk()).andExpect(jsonPath("$.cases.length()").value(1)).andExpect(jsonPath("$.parcels").value(1));

        // POD register: dispatched = awaiting, then delivered with who received it.
        act(owner, id, "dispatch", 2, "{}").andExpect(status().isOk());
        putCases(owner, id, 3, ok).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_NOT_PACKED"));
        call(get(BASE + "/pod-report?state=AWAITING"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].state").value("AWAITING")).andExpect(jsonPath("$.summary.awaiting").value(1))
                .andExpect(jsonPath("$.items[0].days").value(0));
        act(owner, id, "deliver", 3, "{\"receivedBy\":\"Store keeper\"}").andExpect(status().isOk());
        call(get(BASE + "/pod-report"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].state").value("DELIVERED")).andExpect(jsonPath("$.items[0].receivedBy").value("Store keeper"))
                .andExpect(jsonPath("$.summary.delivered").value(1)).andExpect(jsonPath("$.summary.awaiting").value(0));
        call(get(BASE + "/pod-report?state=AWAITING"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/pod-report?state=NOPE"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_POD_STATE_INVALID"));
        call(get(BASE + "/pod-report?from=2026-12-31&to=2026-01-01"), owner).andExpect(status().isBadRequest());

        // Another business sees and changes nothing; a user without the permission is refused.
        World b = world("dc-cases-b");
        call(get(BASE + "/" + id + "/parcels"), b.owner()).andExpect(status().isNotFound());
        putCases(b.owner(), id, 3, ok).andExpect(status().isNotFound());
        call(get(BASE + "/pod-report"), b.owner()).andExpect(jsonPath("$.totalItems").value(0));
        String cashier = staff(owner, "BILLING_OPERATOR", w.books().branch());
        mvc.perform(get(BASE + "/" + id + "/parcels").header("Authorization", cashier)).andExpect(status().isForbidden());
    }

    @Test
    void trackingShowsEveryStageHowLongItHasWaitedAndWhatIsLate() throws Exception {
        World w = world("dc-track");
        SignedUp owner = w.owner();
        String a = pack(w, cline(w.amoxLineId(), "2", null));
        String b = pack(w, cline(w.amoxLineId(), "3", null));
        String c = pack(w, cline(w.cetriLineId(), "1", null));
        act(owner, b, "dispatch", 0, "{\"lrNo\":\"LR-77\"}").andExpect(status().isOk());
        act(owner, c, "dispatch", 0, "{}").andExpect(status().isOk());
        act(owner, c, "deliver", 1, "{\"receivedBy\":\"Gate\"}").andExpect(status().isOk());
        // Challan a has been packed for 5 days: late (the limit is 3).
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update delivery_challan set packed_at = now() - interval '5 days' where id = ?::uuid", a));
        String open = TRACK + "";
        call(get(open), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].id").value(a)).andExpect(jsonPath("$.items[0].stage").value("PACKED"))
                .andExpect(jsonPath("$.items[0].late").value(true)).andExpect(jsonPath("$.items[0].days").value(5)).andExpect(jsonPath("$.items[1].lrNo").value("LR-77")).andExpect(jsonPath("$.items[1].late").value(false))
                .andExpect(jsonPath("$.summary.packed").value(1)).andExpect(jsonPath("$.summary.inTransit").value(1)).andExpect(jsonPath("$.summary.late").value(1)).andExpect(jsonPath("$.summary.deliveredThisWeek").value(1))
                .andExpect(jsonPath("$.summary.lateAfterDays").value(3));
        call(get(TRACK + "?lateOnly=true"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(a));
        call(get(TRACK + "?stage=DELIVERED"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(c)).andExpect(jsonPath("$.items[0].late").value(false));
        call(get(TRACK + "?stage=DISPATCHED&q=lr-77"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(TRACK + "?q=zzzz"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(TRACK + "?stage=NOPE"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_TRACK_STAGE_INVALID"));
        call(get(TRACK + "?q=a"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_TRACK_SEARCH_TOO_SHORT"));
        // A cancelled challan is not tracked; another business sees nothing; a user without the permission is refused.
        act(owner, a, "cancel", 0, "{\"reason\":\"Customer asked\"}").andExpect(status().isOk());
        call(get(TRACK + "?lateOnly=true"), owner).andExpect(jsonPath("$.totalItems").value(0));
        World other = world("dc-track-b");
        call(get(TRACK + "?stage=DELIVERED"), other.owner()).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.summary.packed").value(0));
        mvc.perform(get(TRACK).header("Authorization", staff(owner, "BILLING_OPERATOR", w.books().branch()))).andExpect(status().isForbidden());
    }

    private ResultActions putCases(SignedUp who, String id, long version, String body) throws Exception {
        return call(put(BASE + "/" + id + "/parcels").contentType(JSON).header("If-Match", "\"" + version + "\"").content(body), who);
    }

    @Test
    void permissionsBranchAndAnotherBusinessSeesNothing() throws Exception {
        World a = world("dc-tenant-a");
        World b = world("dc-tenant-b");
        String id = pack(a, cline(a.amoxLineId(), "1", null));

        call(get(BASE), b.owner()).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/" + id), b.owner()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_NOT_FOUND"));
        call(get(BASE + "/pending/" + a.orderId()), b.owner()).andExpect(status().isNotFound());
        act(b.owner(), id, "dispatch", 0, "{}").andExpect(status().isNotFound());
        act(b.owner(), id, "deliver", 0, "{\"receivedBy\":\"X\"}").andExpect(status().isNotFound());
        act(b.owner(), id, "lr", 0, "{\"lrNo\":\"X\"}").andExpect(status().isNotFound());
        act(b.owner(), id, "cancel", 0, "{\"reason\":\"X\"}").andExpect(status().isNotFound());
        // B can't pack A's order, nor use A's transporter or lines.
        call(post(BASE).contentType(JSON).content(cbody(a.orderId(), 1, null, cline(a.amoxLineId(), "1", null))), b.owner())
                .andExpect(status().isNotFound());
        call(post(BASE).contentType(JSON).content(cbody(b.orderId(), 1, null, cline(a.amoxLineId(), "1", null))), b.owner())
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_CHALLAN_LINE_NOT_FOUND"));
        UUID aLorry = transporter(a.owner(), "A Carriers", true);
        String bPacked = pack(b, cline(b.amoxLineId(), "1", null));
        act(b.owner(), bPacked, "dispatch", 0, "{\"transporterId\":\"%s\"}".formatted(aLorry)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_TRANSPORTER_INVALID"));
        assertThat(jdbcCount(a.owner(), "select count(*) from delivery_challan where status = 'PACKED'")).isEqualTo(1);
        assertThat(dispatchFor(b.owner(), LocalDate.now(clock)).get(0).count()).isEqualTo(1L);

        // A signed-out call, and a role without the permission, are refused.
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        String cashier = staff(a.owner(), "BILLING_OPERATOR", a.books().branch());
        mvc.perform(get(BASE).header("Authorization", cashier)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(BASE + "/" + id + "/dispatch").contentType(JSON).content("{}").header("Authorization", cashier)
                .header("If-Match", "\"0\"")).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/options").header("Authorization", cashier)).andExpect(status().isForbidden());
        // A branch manager who works at no branch can look but not pack.
        String manager = staff(a.owner(), "BRANCH_MANAGER");
        mvc.perform(get(BASE).header("Authorization", manager)).andExpect(status().isOk());
        mvc.perform(post(BASE).contentType(JSON).header("Authorization", manager)
                .content(cbody(a.orderId(), 1, null, cline(a.amoxLineId(), "1", null)))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_CHALLAN_BRANCH_INVALID"));
    }


    // ---------------------------------------------------------------- dispatch checking (WHS-19)

    private static final String CHECKS = "/api/v1/dispatch-checks";

    private void barcodeAndBatch(World w, UUID item, String code, String batchNo) {
        TenantContext.callAs(w.owner().tenantId(), w.owner().userId(), () -> {
            jdbc.update("""
                    insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                    values (?, ?, ?, ?, 'OTHER', now(), now())""", Uuids.v7(), w.owner().tenantId(), item, code);
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, created_at, updated_at)
                    values (?, ?, ?, ?, ?, current_date + 400, 10, now(), now())""", Uuids.v7(), w.owner().tenantId(),
                    w.books().branch(), item, batchNo);
            return null;
        });
    }

    private ResultActions scan(SignedUp who, String check, String code, String batch, String qty) throws Exception {
        return call(post(CHECKS + "/" + check + "/scans").contentType(JSON).content("{\"code\":\"%s\",\"batchNo\":\"%s\"%s}"
                .formatted(code, batch, qty == null ? "" : ",\"qty\":\"" + qty + "\"")), who);
    }

    @Test
    void checkersScanAgainstTheChallanAndOnlyAFullMatchCompletes() throws Exception {
        World w = world("dc-check");
        barcodeAndBatch(w, w.amox(), "AMOX-250", "B-AMOX");
        barcodeAndBatch(w, w.cetri(), "CETRI-10", "B-CET");
        String challan = pack(w, cline(w.amoxLineId(), "6", "1"), cline(w.cetriLineId(), "5", null));
        SignedUp owner = w.owner();
        call(get(CHECKS + "/by-challan/" + challan), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_DISPATCH_CHECK_NOT_FOUND"));

        String started = call(post(CHECKS + "/by-challan/" + challan), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.allMatch").value(false))
                .andExpect(jsonPath("$.rows.length()").value(2)).andExpect(jsonPath("$.rows[0].expected").value("7.000"))
                .andExpect(jsonPath("$.rows[0].outcome").value("SHORT")).andReturn().getResponse().getContentAsString();
        String check = JsonPath.read(started, "$.id");
        // A second checker opening it gets the same check.
        call(post(CHECKS + "/by-challan/" + challan), owner).andExpect(jsonPath("$.id").value(check));

        scan(owner, check, "AMOX-250", "B-AMOX", "5").andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("SHORT"));
        String over = scan(owner, check, "AMOX-250", "b-amox", "3").andExpect(jsonPath("$.outcome").value("OVER"))
                .andReturn().getResponse().getContentAsString();
        String overScan = JsonPath.read(over, "$.scan.id");
        scan(owner, check, "CETRI-10", "B-CET", "5").andExpect(jsonPath("$.outcome").value("MATCH"));
        // Over-scanned: completing is refused until the extra scan is removed.
        long version = ((Number) JsonPath.read(call(get(CHECKS + "/" + check), owner).andReturn().getResponse().getContentAsString(),
                "$.version")).longValue();
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"" + version + "\""), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_DISPATCH_CHECK_MISMATCH"));
        call(delete(CHECKS + "/" + check + "/scans/" + overScan), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].scanned").value("5.000"));
        scan(owner, check, "AMOX-250", "B-AMOX", "2").andExpect(jsonPath("$.outcome").value("MATCH"));

        // Field rules and unknowns.
        scan(owner, check, "NOPE-1", "B-AMOX", null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_DISPATCH_CHECK_ITEM_NOT_FOUND"));
        scan(owner, check, "AMOX-250", "NO-SUCH", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_DISPATCH_CHECK_BATCH_UNKNOWN"));
        scan(owner, check, "AMOX-250", "B-AMOX", "0").andExpect(status().isBadRequest());
        call(post(CHECKS + "/" + check + "/scans").contentType(JSON).content("{\"code\":\"\",\"batchNo\":\"\"}"), owner)
                .andExpect(status().isBadRequest());

        version = ((Number) JsonPath.read(call(get(CHECKS + "/" + check), owner).andReturn().getResponse().getContentAsString(),
                "$.version")).longValue();
        call(post(CHECKS + "/" + check + "/complete"), owner).andExpect(status().isPreconditionRequired());
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"" + (version + 5) + "\""), owner)
                .andExpect(status().isConflict());
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"" + version + "\""), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED")).andExpect(jsonPath("$.allMatch").value(true))
                .andExpect(jsonPath("$.checkers.length()").value(1));
        scan(owner, check, "AMOX-250", "B-AMOX", "1").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_DISPATCH_CHECK_CLOSED"));
        // The packing slip shows who checked.
        call(get(BASE + "/" + challan), owner).andExpect(jsonPath("$.checkers.length()").value(1));
        call(get(CHECKS + "?status=COMPLETED"), owner).andExpect(jsonPath("$.items.length()").value(1));
        call(get(CHECKS + "?status=OPEN"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(CHECKS + "?status=LOST"), owner).andExpect(status().isBadRequest());
        // One entry each: started, 4 accepted scans, 1 removed scan, completed. Refused calls and re-opening record nothing.
        assertThat(auditCount(owner, "DISPATCH_CHECK")).isEqualTo(7);
        // A dispatched challan can't be checked.
        String packed2 = pack(w, cline(w.amoxLineId(), "1", null));
        call(post(BASE + "/" + packed2 + "/dispatch").contentType(JSON).header("If-Match", "\"0\"").content("{}"), owner)
                .andExpect(status().isOk());
        call(post(CHECKS + "/by-challan/" + packed2), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_DISPATCH_CHECK_NOT_PACKED"));
    }

    @Test
    void dispatchChecksArePermissionedAndInvisibleToAnotherBusiness() throws Exception {
        World a = world("dc-check-a");
        World b = world("dc-check-b");
        barcodeAndBatch(a, a.amox(), "AMOX-A", "B-A");
        String challan = pack(a, cline(a.amoxLineId(), "1", null));
        String check = JsonPath.read(call(post(CHECKS + "/by-challan/" + challan), a.owner()).andReturn().getResponse()
                .getContentAsString(), "$.id");

        call(get(CHECKS), b.owner()).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        call(get(CHECKS + "/" + check), b.owner()).andExpect(status().isNotFound());
        call(get(CHECKS + "/by-challan/" + challan), b.owner()).andExpect(status().isNotFound());
        call(post(CHECKS + "/by-challan/" + challan), b.owner()).andExpect(status().isNotFound());
        scan(b.owner(), check, "AMOX-A", "B-A", null).andExpect(status().isNotFound());
        call(delete(CHECKS + "/" + check + "/scans/" + UUID.randomUUID()), b.owner()).andExpect(status().isNotFound());
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"0\""), b.owner()).andExpect(status().isNotFound());

        mvc.perform(get(CHECKS)).andExpect(status().isUnauthorized());
        String cashier = staff(a.owner(), "BILLING_OPERATOR", a.books().branch());
        mvc.perform(get(CHECKS).header("Authorization", cashier)).andExpect(status().isForbidden());
        mvc.perform(post(CHECKS + "/by-challan/" + challan).header("Authorization", cashier)).andExpect(status().isForbidden());
        // A manager who works at no branch can look but not start a check.
        String manager = staff(a.owner(), "BRANCH_MANAGER");
        mvc.perform(get(CHECKS).header("Authorization", manager)).andExpect(status().isOk());
        String packed = pack(a, cline(a.amoxLineId(), "1", null));
        mvc.perform(post(CHECKS + "/by-challan/" + packed).header("Authorization", manager))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_DISPATCH_CHECK_BRANCH_INVALID"));
    }

    // ---------------------------------------------------------------- helpers

    private void post400(SignedUp who, String json) throws Exception {
        call(post(BASE).contentType(JSON).content(json), who).andExpect(status().isBadRequest());
    }

    private ResultActions confirmOrder(SignedUp who, String id) throws Exception {
        return call(post(ORDERS + "/" + id + "/confirm").header("If-Match", "\"0\""), who);
    }

    private ResultActions confirm(SignedUp who, String id, long version) throws Exception {
        return call(post(BASE + "/" + id + "/confirm").header("If-Match", "\"" + version + "\""), who);
    }

    private ResultActions cancel(SignedUp who, String id, long version, String reason) throws Exception {
        return call(post(BASE + "/" + id + "/cancel").contentType(JSON).header("If-Match", "\"" + version + "\"")
                .content("{\"reason\":\"%s\"}".formatted(reason)), who);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String line(UUID item, String qty, String rate) {
        return line(item, qty, "0", rate, "0");
    }

    private static String line(UUID item, String qty, String free, String rate, String discount) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\",\"freeQty\":\"%s\",\"rate\":\"%s\",\"discountPct\":\"%s\"}"
                .formatted(item, qty, free, rate, discount);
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

    private String createOrder(SignedUp who, UUID customer, String... lines) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(body(customer, null, null, null, lines)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private int auditCount(SignedUp who) {
        return jdbcCount(who, "select count(*) from audit_log where entity_type = 'SALES_ORDER'");
    }

    private Integer jdbcCount(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private void assertRejected(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** The owner sets the series up through the real endpoint (PLT-05), like a pharmacy would. */
    private String series(SignedUp owner, UUID branch, UUID fy, String prefix) throws Exception {
        return series(owner, branch, fy, prefix, "SO");
    }

    private String series(SignedUp owner, UUID branch, UUID fy, String prefix, String docType) throws Exception {
        String res = call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}"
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

    private void partyTerms(SignedUp who, UUID party, String creditLimit, String maxDiscount) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set credit_limit = ?::numeric, max_discount_pct = ?::numeric where id = ?", creditLimit,
                maxDiscount, party));
    }

    private UUID transporter(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into transporter (id, tenant_id, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, now(), now())""", id, who.tenantId(), name, active));
        return id;
    }
}
