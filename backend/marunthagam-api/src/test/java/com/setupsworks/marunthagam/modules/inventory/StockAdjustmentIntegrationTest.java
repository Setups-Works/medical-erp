package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Stock adjustment (/inventory/adjustments, INV-07) on PostgreSQL 17, the first writer of the stock ledger: recording
 * without moving stock, every validation layer, Idempotency-Key replays, approval writing movements and balances in one
 * transaction (and nothing when it fails), maker-checker, reject / cancel, stale ETags, concurrency, the database
 * triggers and constraints, permissions and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class StockAdjustmentIntegrationTest {

    private static final String URL = "/api/v1/stock-adjustments";
    private static final String REASONS = "/api/v1/stock-adjustment-reasons";
    private static final String PICKER = "/api/v1/stock/batches/pick";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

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

    /** One tenant's stock: batches b1 (10) and b2 (5) of two medicines, an expired, a blocked and an empty one. */
    private record World(UUID main, UUID second, UUID b1, UUID b2, UUID expired, UUID blocked, UUID empty,
            UUID otherBranch) {
    }

    // ================================================================ create

    @Test
    void createRecordsAPendingAdjustmentWithoutMovingStockAndChecksEveryRule() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjcreate", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");

        // The reasons are data: five seeded, in order, with their direction (EXPIRED came with the destruction register).
        mvc.perform(get(REASONS).header("Authorization", pharmacist)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(5)).andExpect(jsonPath("$.items[0].code").value("DAMAGE"))
                .andExpect(jsonPath("$.items[0].direction").value("DECREASE"))
                .andExpect(jsonPath("$.items[3].code").value("CORRECTION"))
                .andExpect(jsonPath("$.items[3].direction").value("ANY"))
                .andExpect(jsonPath("$.items[4].code").value("EXPIRED"))
                .andExpect(jsonPath("$.items[4].direction").value("DECREASE"))
                .andExpect(jsonPath("$.totalItems").value(5));

        MvcResult created = create(pharmacist, body("DAMAGE", "  Strip   crushed in transit ", line(w.b1(), "-2"),
                line(w.b2(), "-1.5")), "key-create-0001").andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location")).andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.matchesPattern("ADJ/\\d\\d-\\d\\d/000001")))
                .andExpect(jsonPath("$.reasonCode").value("DAMAGE")).andExpect(jsonPath("$.reasonLabel").value("Damage"))
                .andExpect(jsonPath("$.note").value("Strip crushed in transit"))
                .andExpect(jsonPath("$.branchName").value("Main shop")).andExpect(jsonPath("$.lineCount").value(2))
                .andExpect(jsonPath("$.createdByName").value("Staff PHARMACIST"))
                .andExpect(jsonPath("$.decidedBy").doesNotExist()).andExpect(jsonPath("$.decidedAt").doesNotExist())
                .andExpect(jsonPath("$.lines[0].lineNo").value(1)).andExpect(jsonPath("$.lines[0].qtyChange").value("-2.0000"))
                .andExpect(jsonPath("$.lines[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.lines[0].batchNo").value("B1"))
                .andExpect(jsonPath("$.lines[0].qtyBefore").doesNotExist())
                .andExpect(jsonPath("$.lines[0].qtyAfter").doesNotExist())
                .andExpect(jsonPath("$.lines[1].qtyChange").value("-1.5000")).andReturn();
        assertThat(created.getResponse().getHeader("Location")).endsWith(
                "/api/v1/stock-adjustments/" + JsonPath.read(created.getResponse().getContentAsString(), "$.id"));
        // Recording moves nothing: no movement, balances as they were.
        assertThat(count(owner, "select count(*) from inventory_movement")).isZero();
        assertThat(qty(owner, w.b1())).isEqualByComparingTo("10");
        assertThat(qty(owner, w.b2())).isEqualByComparingTo("5");
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'STOCK_ADJUSTMENT' and action = 'CREATE'"))
                .isEqualTo(1);

        // Field errors, all at once (layer 2): lines, note, reason shape.
        create(pharmacist, "{\"reasonCode\":\"damage\",\"note\":\"  \",\"lines\":[]}", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'reasonCode')].code").value("PATTERN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'note')].code").value("NOT_BLANK"))
                .andExpect(jsonPath("$.errors[?(@.field == 'lines')].code").value("NOT_EMPTY"));
        create(pharmacist, "{\"reasonCode\":\"DAMAGE\",\"note\":\"Valid note\",\"lines\":[{\"qtyChange\":\"1\"}]}", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'lines[0].batchId')].code").value("NOT_NULL"));
        for (String bad : new String[] { "1e3", "+2", "2,5", "1.00001", "abc", "", "1234567890123456" }) {
            create(pharmacist, body("CORRECTION", "Bad quantity", line(w.b1(), bad)), null)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines[0].qtyChange"));
        }
        create(pharmacist, body("CORRECTION", "Zero change", line(w.b1(), "0.0000")), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines[0].qtyChange"))
                .andExpect(jsonPath("$.errors[0].code").value("NON_ZERO"));
        // Layer 3 note length is measured after tidying: "a  b" is 3 characters, "a b" too short? "ab " is 2.
        create(pharmacist, body("CORRECTION", " ab ", line(w.b1(), "1")), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("note")).andExpect(jsonPath("$.errors[0].code").value("SIZE"));
        create(pharmacist, body("CORRECTION", "x".repeat(201), line(w.b1(), "1")), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("note"));
        create(pharmacist, body("CORRECTION", "Bell\\u0007", line(w.b1(), "1")), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("note"));
        // More lines than meno.inventory.adjustment-max-lines (100): refused before any lookup.
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            many.add(line(UUID.randomUUID(), "1"));
        }
        create(pharmacist, body("CORRECTION", "Too many", many.toArray(new String[0])), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines"))
                .andExpect(jsonPath("$.errors[0].code").value("SIZE"));
        create(pharmacist, body("CORRECTION", "Idempotency key shape", line(w.b1(), "1")), "short")
                .andExpect(status().isBadRequest());

        // Rules (layer 3).
        create(pharmacist, body("NOPE", "Unknown reason", line(w.b1(), "-1")), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_REASON_UNKNOWN"));
        create(pharmacist, body("DAMAGE", "Wrong direction", line(w.b1(), "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_DIRECTION_MISMATCH"));
        create(pharmacist, body("CORRECTION", "Same batch twice", line(w.b1(), "1"), line(w.b1(), "-1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_DUPLICATE_BATCH"));
        create(pharmacist, body("CORRECTION", "Two branches", line(w.b1(), "1"), line(w.otherBranch(), "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_MIXED_BRANCHES"));
        create(pharmacist, body("CORRECTION", "Expired batch", line(w.expired(), "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED"));
        create(pharmacist, body("CORRECTION", "Blocked batch", line(w.blocked(), "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.batchNo").value("BLOCKED"));
        create(pharmacist, body("CORRECTION", "Too much", line(w.b1(), "-10.0001")), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_NEGATIVE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.batchNo").value("B1"));
        create(pharmacist, body("CORRECTION", "Unknown batch", line(UUID.randomUUID(), "1")), null)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INVENTORY_BATCH_NOT_FOUND"));
        // The branch with no ADJ number series cannot record yet; nothing is left half-made.
        create(pharmacist, body("CORRECTION", "No series here", line(w.otherBranch(), "1")), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"));
        // Decreasing an expired / blocked batch (a write-off) and filling an empty active one are allowed.
        create(pharmacist, body("DAMAGE", "Write off the expired strip", line(w.expired(), "-3")), null)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("000002")));
        create(pharmacist, body("CORRECTION", "Found stock in the empty batch", line(w.empty(), "4")), null)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("000003")));
        // Failures took no document and no number: three real documents, numbered 1 to 3.
        assertThat(count(owner, "select count(*) from stock_adjustment")).isEqualTo(3);
        assertThat(count(owner, "select issued_count from number_series")).isEqualTo(3);
    }

    @Test
    void sameIdempotencyKeyReturnsTheOriginalNeverADuplicate() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjidem", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String other = staffBearer(owner, "INVENTORY_MANAGER");
        String json = body("CORRECTION", "Counted twice", line(w.b1(), "-1"));

        String first = create(pharmacist, json, "idem-key-0001").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        MvcResult replay = create(pharmacist, json, "idem-key-0001").andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value((String) JsonPath.read(first, "$.id")))
                .andExpect(jsonPath("$.docNo").value((String) JsonPath.read(first, "$.docNo"))).andReturn();
        assertThat(replay.getResponse().getHeader("ETag")).isEqualTo("\"0\"");
        assertThat(count(owner, "select count(*) from stock_adjustment")).isEqualTo(1);
        assertThat(count(owner, "select issued_count from number_series")).isEqualTo(1); // no number burned

        // The same key with different content is refused; a different person's key is their own.
        create(pharmacist, body("CORRECTION", "Counted twice", line(w.b1(), "-2")), "idem-key-0001")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_IDEMPOTENCY_KEY_REUSED"));
        create(pharmacist, body("CORRECTION", "Another note", line(w.b1(), "-1")), "idem-key-0001")
                .andExpect(status().isConflict());
        create(other, json, "idem-key-0001").andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"));
        assertThat(count(owner, "select count(*) from stock_adjustment")).isEqualTo(2);
        // Without a key every call is a new document.
        create(pharmacist, json, null).andExpect(status().isCreated());
        create(pharmacist, json, null).andExpect(status().isCreated());
        assertThat(count(owner, "select count(*) from stock_adjustment")).isEqualTo(4);

        // A replay still returns the original after that adjustment was approved (it never re-checks stock).
        String approver = staffBearer(owner, "BRANCH_MANAGER");
        UUID id = UUID.fromString(JsonPath.read(first, "$.id"));
        decide(approver, id, 0, "approve", null).andExpect(status().isOk());
        create(pharmacist, json, "idem-key-0001").andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true")).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(count(owner, "select count(*) from inventory_movement")).isEqualTo(1);
    }

    @Test
    void twoRequestsWithOneKeyAtTheSameTimeMakeOneDocument() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjrace", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String json = body("CORRECTION", "Racing retries", line(w.b1(), "-1"));
        List<Integer> statuses = parallel(
                () -> create(pharmacist, json, "race-key-0001").andReturn().getResponse().getStatus(),
                () -> create(pharmacist, json, "race-key-0001").andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactly(201, 201);
        assertThat(count(owner, "select count(*) from stock_adjustment")).isEqualTo(1);
        assertThat(count(owner, "select issued_count from number_series")).isEqualTo(1);
    }

    // ================================================================ approve

    @Test
    void approveWritesMovementsAndBalancesInOneTransaction() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjapprove", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String manager = staffBearer(owner, "BRANCH_MANAGER");

        String json = create(pharmacist, body("CORRECTION", "Stock count correction", line(w.b1(), "-4"),
                line(w.b2(), "2.5"), line(w.empty(), "6")), null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(json, "$.id"));

        // Rules about who and how: permission, If-Match, maker-checker.
        decide(pharmacist, id, 0, "approve", null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        call(post(URL + "/" + id + "/approve"), manager).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        decide(manager, id, 7, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        decide(manager, id, 0, "approve", "x").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("decisionNote"));
        assertThat(count(owner, "select count(*) from inventory_movement")).isZero();

        MvcResult approved = decide(manager, id, 0, "approve", "Checked on the shelf").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedByName").value("Staff BRANCH_MANAGER"))
                .andExpect(jsonPath("$.decidedAt").exists()).andExpect(jsonPath("$.decisionNote").value("Checked on the shelf"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.lines[0].qtyBefore").value("10.0000"))
                .andExpect(jsonPath("$.lines[0].qtyChange").value("-4.0000"))
                .andExpect(jsonPath("$.lines[0].qtyAfter").value("6.0000"))
                .andExpect(jsonPath("$.lines[1].qtyBefore").value("5.0000"))
                .andExpect(jsonPath("$.lines[1].qtyAfter").value("7.5000"))
                .andExpect(jsonPath("$.lines[2].qtyBefore").value("0.0000"))
                .andExpect(jsonPath("$.lines[2].qtyAfter").value("6.0000")).andReturn();
        assertThat(approved.getResponse().getContentAsString()).contains(w.b1().toString());

        // The ledger and the cache agree: one ADJUSTMENT movement per line pointing back at the document and its line.
        assertThat(qty(owner, w.b1())).isEqualByComparingTo("6");
        assertThat(qty(owner, w.b2())).isEqualByComparingTo("7.5");
        assertThat(qty(owner, w.empty())).isEqualByComparingTo("6"); // its balance row was created by the approval
        assertThat(count(owner, "select count(*) from inventory_movement where movement_type = 'ADJUSTMENT' "
                + "and source_type = 'STOCK_ADJUSTMENT' and source_id = '" + id + "' and source_line_id is not null"))
                .isEqualTo(3);
        assertThat(decimal(owner, "select sum(qty_change) from inventory_movement where batch_id = '" + w.b1() + "'"))
                .isEqualByComparingTo("-4");
        assertThat(decimal(owner, "select sum(qty_change) from inventory_movement where batch_id = '" + w.empty() + "'"))
                .isEqualByComparingTo("6");
        assertThat(count(owner, "select count(*) from inventory_movement where created_by is not null "
                + "and branch_id = '" + w.main() + "'")).isEqualTo(3);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'STOCK_ADJUSTMENT' and action = 'APPROVE'"))
                .isEqualTo(1);
        // The stock overview sees it: Amoxicillin on hand 6 + 6 (empty batch is another medicine? same item) is read back.
        call(get("/api/v1/stock/items/" + itemOf(owner, w.b1()) + "/batches"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.batches[?(@.batchNo == 'B1')].qty").value("6.0000"));

        // Decided means final: a second approval, a reject and a cancel are all refused; nothing moves again.
        decide(manager, id, 1, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_NOT_PENDING"));
        decide(manager, id, 0, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        decide(manager, id, 1, "reject", "Changed my mind").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_NOT_PENDING"));
        decide(pharmacist, id, 1, "cancel", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_NOT_PENDING"));
        assertThat(count(owner, "select count(*) from inventory_movement")).isEqualTo(3);
        assertThat(qty(owner, w.b1())).isEqualByComparingTo("6");
    }

    @Test
    void anApprovalThatCannotBeAppliedChangesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjatomic", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String manager = staffBearer(owner, "BRANCH_MANAGER");

        // Both adjustments fit on their own (b1 has 10). The first line of the second (b2 -1) would succeed.
        UUID first = idOf(create(pharmacist, body("CORRECTION", "First takes eight", line(w.b1(), "-8")), null)
                .andExpect(status().isCreated()));
        UUID second = idOf(create(pharmacist, body("CORRECTION", "Second takes eight too", line(w.b2(), "-1"),
                line(w.b1(), "-8")), null).andExpect(status().isCreated()));
        decide(manager, first, 0, "approve", null).andExpect(status().isOk());
        assertThat(qty(owner, w.b1())).isEqualByComparingTo("2");

        // Stock changed since it was written: 409, and the b2 line that fit is rolled back too.
        decide(manager, second, 0, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_NEGATIVE_NOT_ALLOWED")).andExpect(jsonPath("$.batchNo").value("B1"));
        assertThat(qty(owner, w.b1())).isEqualByComparingTo("2");
        assertThat(qty(owner, w.b2())).isEqualByComparingTo("5");
        assertThat(count(owner, "select count(*) from inventory_movement")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from stock_adjustment_line where qty_before is not null")).isEqualTo(1);
        call(get(URL + "/" + second), owner).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.lines[0].qtyAfter").doesNotExist());
        // It can still be rejected (or cancelled) instead.
        decide(manager, second, 0, "reject", "Stock moved, please redo").andExpect(status().isOk());

        // An increase to a batch that was blocked or expired after the line was written is refused at approval.
        UUID third = idOf(create(pharmacist, body("CORRECTION", "Put two back", line(w.b2(), "2")), null)
                .andExpect(status().isCreated()));
        exec(owner, "update batch set status = 'BLOCKED' where id = '" + w.b2() + "'");
        decide(manager, third, 0, "approve", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED"));
        assertThat(qty(owner, w.b2())).isEqualByComparingTo("5");
        // ...but a decrease of that blocked batch is fine (a write-off).
        UUID fourth = idOf(create(pharmacist, body("DAMAGE", "Write off the blocked batch", line(w.b2(), "-5")), null)
                .andExpect(status().isCreated()));
        decide(manager, fourth, 0, "approve", null).andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].qtyAfter").value("0.0000"));
        assertThat(qty(owner, w.b2())).isEqualByComparingTo("0");
    }

    @Test
    void twoApprovalsRacingForTheSameStockOnlyOneWins() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjlock", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        UUID a = idOf(create(pharmacist, body("CORRECTION", "Takes seven", line(w.b1(), "-7")), null).andExpect(status().isCreated()));
        UUID b = idOf(create(pharmacist, body("CORRECTION", "Takes seven too", line(w.b1(), "-7")), null).andExpect(status().isCreated()));

        List<Integer> statuses = parallel(
                () -> decide(manager, a, 0, "approve", null).andReturn().getResponse().getStatus(),
                () -> decide(manager, b, 0, "approve", null).andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(qty(owner, w.b1())).isEqualByComparingTo("3"); // never below zero, never both
        assertThat(count(owner, "select count(*) from inventory_movement")).isEqualTo(1);

        // The same document approved twice at once: one 200, the other a conflict, one movement.
        UUID c = idOf(create(pharmacist, body("CORRECTION", "Takes one", line(w.b1(), "-1")), null).andExpect(status().isCreated()));
        List<Integer> same = parallel(
                () -> decide(manager, c, 0, "approve", null).andReturn().getResponse().getStatus(),
                () -> decide(manager, c, 0, "approve", null).andReturn().getResponse().getStatus());
        assertThat(same).containsExactlyInAnyOrder(200, 409);
        assertThat(qty(owner, w.b1())).isEqualByComparingTo("2");
        assertThat(count(owner, "select count(*) from inventory_movement")).isEqualTo(2);
    }

    // ================================================================ reject, cancel, self approval

    @Test
    void rejectCancelAndSelfApprovalLeaveStockAlone() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjreject", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        String inventory = staffBearer(owner, "INVENTORY_MANAGER");

        // Maker-checker: the person who wrote it cannot approve or reject it, even holding the permission.
        UUID mine = idOf(create(owner.bearer(), body("CORRECTION", "Written by the owner", line(w.b1(), "-1")), null)
                .andExpect(status().isCreated()));
        decide(owner.bearer(), mine, 0, "approve", null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_SELF_APPROVAL"));
        decide(owner.bearer(), mine, 0, "reject", "Not my business").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_SELF_APPROVAL"));
        assertThat(count(owner, "select count(*) from inventory_movement")).isZero();
        decide(manager, mine, 0, "approve", null).andExpect(status().isOk()); // somebody else can

        UUID id = idOf(create(pharmacist, body("THEFT", "Missing from the counter drawer", line(w.b1(), "-2")), null)
                .andExpect(status().isCreated()));
        // Reject needs a reason of 3 to 200 characters.
        call(post(URL + "/" + id + "/reject").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{}"),
                manager).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("decisionNote"));
        decide(manager, id, 0, "reject", " no ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("decisionNote"));
        decide(manager, id, 0, "reject", "x".repeat(201)).andExpect(status().isBadRequest());
        call(post(URL + "/" + id + "/reject").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"decisionNote\":\"Fine\"}"), pharmacist).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        call(post(URL + "/" + id + "/reject").contentType(MediaType.APPLICATION_JSON).content("{\"decisionNote\":\"Fine\"}"),
                manager).andExpect(status().isPreconditionRequired());
        decide(manager, id, 5, "reject", "Not enough evidence").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        decide(manager, id, 0, "reject", " Not   enough evidence ").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionNote").value("Not enough evidence"))
                .andExpect(jsonPath("$.decidedByName").value("Staff BRANCH_MANAGER"))
                .andExpect(jsonPath("$.lines[0].qtyAfter").doesNotExist());
        assertThat(qty(owner, w.b1())).isEqualByComparingTo("9"); // only the owner's approved -1
        assertThat(count(owner, "select count(*) from inventory_movement")).isEqualTo(1);
        decide(manager, id, 1, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_NOT_PENDING"));

        // Cancel: only the creator, with If-Match, only while pending.
        UUID cancelMe = idOf(create(pharmacist, body("SAMPLE", "Sample for the doctor", line(w.b2(), "-1")), null)
                .andExpect(status().isCreated()));
        decide(inventory, cancelMe, 0, "cancel", null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_CREATOR_ONLY"));
        decide(manager, cancelMe, 0, "cancel", null).andExpect(status().isForbidden());
        call(post(URL + "/" + cancelMe + "/cancel"), pharmacist).andExpect(status().isPreconditionRequired());
        decide(pharmacist, cancelMe, 3, "cancel", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        decide(pharmacist, cancelMe, 0, "cancel", null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.decidedByName").value("Staff PHARMACIST")).andExpect(header().string("ETag", "\"1\""));
        decide(manager, cancelMe, 1, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_NOT_PENDING"));
        decide(pharmacist, cancelMe, 1, "cancel", null).andExpect(status().isConflict());
        assertThat(qty(owner, w.b2())).isEqualByComparingTo("5");
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'STOCK_ADJUSTMENT' "
                + "and action in ('REJECT', 'CANCEL')")).isEqualTo(2);
        // Not found, whatever the verb.
        for (String verb : new String[] { "approve", "reject", "cancel" }) {
            decide(manager, UUID.randomUUID(), 0, verb, "Some reason").andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_NOT_FOUND"));
        }
    }

    // ================================================================ read

    @Test
    void listFiltersPagesAndShowsOneAdjustment() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjlist", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        UUID one = idOf(create(pharmacist, body("DAMAGE", "Broken ampoules", line(w.b1(), "-1")), null).andExpect(status().isCreated()));
        UUID two = idOf(create(pharmacist, body("SAMPLE", "Rep sample", line(w.b2(), "-1")), null).andExpect(status().isCreated()));
        UUID three = idOf(create(pharmacist, body("CORRECTION", "Recount shelf", line(w.b1(), "1"), line(w.b2(), "1")), null)
                .andExpect(status().isCreated()));
        decide(manager, one, 0, "approve", null).andExpect(status().isOk());
        decide(manager, two, 0, "reject", "Not allowed").andExpect(status().isOk());

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].id").value(three.toString())) // newest first
                .andExpect(jsonPath("$.items[0].lineCount").value(2)).andExpect(jsonPath("$.items[0].status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.items[0].lines").doesNotExist())
                .andExpect(jsonPath("$.items[0].createdByName").value("Staff PHARMACIST"))
                .andExpect(jsonPath("$.items[2].status").value("APPROVED"));
        call(get(URL + "?status=APPROVED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(one.toString()));
        call(get(URL + "?status=REJECTED"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?status=CANCELLED"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?status=BOGUS"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?branchId=" + w.main()), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(URL + "?branchId=" + w.second()), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(URL + "?q=ampoule"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=ADJ/"), owner).andExpect(jsonPath("$.totalItems").value(3)); // by number
        call(get(URL + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0)); // literal %%, not a wildcard
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        call(get(URL + "?from=" + TODAY + "&to=" + TODAY), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(URL + "?from=" + TODAY.plusDays(1)), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?to=" + TODAY.minusDays(1)), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?from=" + TODAY.plusDays(1) + "&to=" + TODAY), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_DATE_RANGE_INVALID"));
        call(get(URL + "?from=not-a-date"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.totalItems").value(3));
        call(get(URL + "?size=1&page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        call(get(URL + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());

        call(get(URL + "/" + one), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].qtyBefore").value("10.0000"))
                .andExpect(jsonPath("$.lines[0].mrp").value("20.0000"))
                .andExpect(jsonPath("$.lines[0].expiryDate").value(TODAY.plusDays(400).toString()));
        call(get(URL + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_NOT_FOUND"));
        call(get(URL + "/not-a-uuid"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void theBatchPickerListsBatchesWithOrWithoutStock() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjpicker", "items-terms");
        World w = world(owner, true);

        call(get(PICKER), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(6))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.totalPages").value(1));
        call(get(PICKER + "?q=blocked"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchId").value(w.blocked().toString()))
                .andExpect(jsonPath("$.items[0].status").value("BLOCKED")).andExpect(jsonPath("$.items[0].qty").value("4.0000"))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].mrp").value("20.0000"))
                .andExpect(jsonPath("$.items[0].expiryState").value("OK"));
        call(get(PICKER + "?q=expired"), owner).andExpect(jsonPath("$.items[0].expiryState").value("EXPIRED"))
                .andExpect(jsonPath("$.items[0].daysToExpiry").value(-5));
        call(get(PICKER + "?q=empty"), owner).andExpect(jsonPath("$.items[0].qty").value("0.0000")); // no balance row at all
        call(get(PICKER + "?branchId=" + w.second()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchId").value(w.otherBranch().toString()));
        call(get(PICKER + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(PICKER + "?q=x"), owner).andExpect(status().isBadRequest());
        call(get(PICKER + "?size=4&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(PICKER + "?size=101"), owner).andExpect(status().isBadRequest());

        // expiredOnly: expired AND still in stock, by the server's date; an expired batch with no stock is left out.
        UUID expiredEmpty = Uuids.v7();
        batch(owner, w.main(), item(owner, "Cetirizine 10", null), expiredEmpty, "EXP-EMPTY", TODAY.minusDays(9), "ACTIVE", null);
        call(get(PICKER + "?expiredOnly=true"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchId").value(w.expired().toString()))
                .andExpect(jsonPath("$.items[0].expiryState").value("EXPIRED"));
        call(get(PICKER + "?expiredOnly=true&q=amox"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(PICKER + "?expiredOnly=true&q=paracetamol"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(PICKER + "?expiredOnly=true&branchId=" + w.second()), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(PICKER + "?expiredOnly=false"), owner).andExpect(jsonPath("$.totalItems").value(7));
        call(get(PICKER + "?expiredOnly=maybe"), owner).andExpect(status().isBadRequest());
    }

    // ================================================================ database

    @Test
    void theDatabaseKeepsAdjustmentsHonest() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "adjdb", "items-terms");
        World w = world(owner, true);
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        UUID pending = idOf(create(pharmacist, body("CORRECTION", "Pending one", line(w.b1(), "-1")), null).andExpect(status().isCreated()));
        UUID done = idOf(create(pharmacist, body("CORRECTION", "Done one", line(w.b2(), "-1")), null).andExpect(status().isCreated()));
        decide(manager, done, 0, "approve", null).andExpect(status().isOk());

        // A decided adjustment and its lines are final; nothing is ever deleted.
        refused(owner, "update stock_adjustment set note = 'Edited later' where id = '" + done + "'", "final");
        refused(owner, "update stock_adjustment set status = 'CANCELLED' where id = '" + done + "'", "final");
        refused(owner, "delete from stock_adjustment where id = '" + done + "'", "never deleted");
        refused(owner, "delete from stock_adjustment where id = '" + pending + "'", "never deleted");
        refused(owner, "update stock_adjustment_line set qty_after = 99 where adjustment_id = '" + done + "'", "final");
        refused(owner, "delete from stock_adjustment_line where adjustment_id = '" + pending + "'", "never deleted");
        // What a pending one says cannot be edited either; only the decision can move it.
        refused(owner, "update stock_adjustment set note = 'Edited' where id = '" + pending + "'", "cannot be edited");
        refused(owner, "update stock_adjustment_line set qty_change = -5 where adjustment_id = '" + pending + "'",
                "cannot be edited");
        // Constraints: maker-checker, reject needs a reason, pending has no decision, zero change, bad status.
        refused(owner, "update stock_adjustment set status = 'APPROVED', decided_by = created_by, decided_at = now() "
                + "where id = '" + pending + "'", null);
        refused(owner, "update stock_adjustment set status = 'REJECTED', decided_by = '" + owner.userId()
                + "', decided_at = now() where id = '" + pending + "'", null); // no decision note
        refused(owner, "update stock_adjustment set decided_at = now() where id = '" + pending + "'", null);
        refused(owner, "update stock_adjustment set status = 'DONE' where id = '" + pending + "'", null);
        refused(owner, "update stock_adjustment_line set qty_before = 1, qty_after = 5 where adjustment_id = '" + pending
                + "'", null); // after is not before + change
        refused(owner, "update stock_adjustment_line set qty_before = 1 where adjustment_id = '" + pending + "'", null);
        refused(owner, "insert into stock_adjustment_line (id, tenant_id, branch_id, adjustment_id, line_no, batch_id, "
                + "item_id, item_name, batch_no, qty_change, created_at, updated_at) select gen_random_uuid(), tenant_id, "
                + "branch_id, id, 9, '" + w.b2() + "', (select item_id from batch where id = '" + w.b2()
                + "'), 'X', 'B2', 0, now(), now() from stock_adjustment where id = '" + pending + "'", null);
        // One line per batch, and a line's batch must be in the document's branch (composite foreign keys).
        refused(owner, "insert into stock_adjustment_line (id, tenant_id, branch_id, adjustment_id, line_no, batch_id, "
                + "item_id, item_name, batch_no, qty_change, created_at, updated_at) select gen_random_uuid(), tenant_id, "
                + "branch_id, id, 9, '" + w.b1() + "', (select item_id from batch where id = '" + w.b1()
                + "'), 'X', 'B1', 1, now(), now() from stock_adjustment where id = '" + pending + "'", null);
        refused(owner, "insert into stock_adjustment_line (id, tenant_id, branch_id, adjustment_id, line_no, batch_id, "
                + "item_id, item_name, batch_no, qty_change, created_at, updated_at) select gen_random_uuid(), tenant_id, "
                + "branch_id, id, 9, '" + w.otherBranch() + "', (select item_id from batch where id = '" + w.otherBranch()
                + "'), 'X', 'OB', 1, now(), now() from stock_adjustment where id = '" + pending + "'", null);
        refused(owner, "update stock_balance set qty = -1 where batch_id = '" + w.b1() + "'", null);
        // The ledger stays insert-only for approved adjustments too.
        refused(owner, "delete from inventory_movement where source_id = '" + done + "'", "insert-only");
    }

    // ================================================================ permissions and another tenant

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "adja", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "adjb", "items-terms");
        World wa = world(a, true);
        World wb = world(b, true);
        String pharmacist = staffBearer(a, "PHARMACIST");
        String manager = staffBearer(a, "BRANCH_MANAGER");
        UUID idA = idOf(create(pharmacist, body("CORRECTION", "Tenant A document", line(wa.b1(), "-1")), null)
                .andExpect(status().isCreated()));

        // View: OW BM IM PH; create: the same; approve: OW BM only. The billing operator has none of them.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
            mvc.perform(get(URL + "/" + idA).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(REASONS).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(PICKER).header("Authorization", bearer)).andExpect(status().isOk());
            create(bearer, body("CORRECTION", "Written by " + role, line(wa.b2(), "1")), null).andExpect(status().isCreated());
        }
        String billing = staffBearer(a, "BILLING_OPERATOR");
        for (String url : new String[] { URL, URL + "/" + idA, REASONS, PICKER }) {
            mvc.perform(get(url).header("Authorization", billing)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(url)).andExpect(status().isUnauthorized());
        }
        create(billing, body("CORRECTION", "Not allowed", line(wa.b2(), "1")), null).andExpect(status().isForbidden());
        decide(billing, idA, 0, "approve", null).andExpect(status().isForbidden());
        decide(billing, idA, 0, "reject", "Not allowed").andExpect(status().isForbidden());
        decide(billing, idA, 0, "cancel", null).andExpect(status().isForbidden());
        decide(staffBearer(a, "INVENTORY_MANAGER"), idA, 0, "approve", null).andExpect(status().isForbidden());
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());

        // Tenant B: its own lists are its own; A's document, branch and batches are 404, never 403.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(PICKER), b).andExpect(jsonPath("$.totalItems").value(6)).andExpect(jsonPath("$.items[0].batchId")
                .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(wa.b1().toString()))));
        call(get(URL + "/" + idA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_NOT_FOUND"));
        call(get(URL + "?branchId=" + wa.main()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(PICKER + "?branchId=" + wa.main()), b).andExpect(status().isNotFound());
        call(get(PICKER + "?branchId=" + wa.main() + "&expiredOnly=true"), b).andExpect(status().isNotFound());
        call(get(PICKER + "?expiredOnly=true"), b).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchId").value(wb.expired().toString()));
        call(get(REASONS), b).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(5));
        create(b.bearer(), body("CORRECTION", "Into A's batch", line(wa.b1(), "1")), null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_NOT_FOUND"));
        create(b.bearer(), body("CORRECTION", "Mixing tenants", line(wb.b1(), "1"), line(wa.b1(), "1")), null)
                .andExpect(status().isNotFound());
        decide(b.bearer(), idA, 0, "approve", null).andExpect(status().isNotFound());
        decide(b.bearer(), idA, 0, "reject", "Not yours").andExpect(status().isNotFound());
        decide(b.bearer(), idA, 0, "cancel", null).andExpect(status().isNotFound());
        // B uses the same Idempotency-Key as A and gets its own document, not A's.
        create(pharmacist, body("CORRECTION", "Shared key text", line(wa.b1(), "-1")), "shared-key-001").andExpect(status().isCreated());
        create(b.bearer(), body("CORRECTION", "Shared key text", line(wb.b1(), "-1")), "shared-key-001")
                .andExpect(status().isCreated()).andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andExpect(jsonPath("$.branchId").value(wb.main().toString()));
        // A's document is untouched by all of it, and B's stock too.
        call(get(URL + "/" + idA), a).andExpect(jsonPath("$.status").value("PENDING_APPROVAL")).andExpect(jsonPath("$.version").value(0));
        assertThat(count(a, "select count(*) from inventory_movement")).isZero();
        assertThat(qty(b, wb.b1())).isEqualByComparingTo("10");
        // A's approver sees A's data; the number series of B counts only B's documents.
        decide(manager, idA, 0, "approve", null).andExpect(status().isOk());
        assertThat(count(b, "select count(*) from inventory_movement")).isZero();
        assertThat(count(b, "select issued_count from number_series")).isEqualTo(1);
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return call(req, who.bearer());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private ResultActions create(String bearer, String json, String key) throws Exception {
        MockHttpServletRequestBuilder req = post(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (key != null) {
            req.header("Idempotency-Key", key);
        }
        return call(req, bearer);
    }

    /** approve / reject / cancel under If-Match; the note goes in the body for approve and reject. */
    private ResultActions decide(String bearer, UUID id, long version, String verb, String note) throws Exception {
        MockHttpServletRequestBuilder req = post(URL + "/" + id + "/" + verb).header("If-Match", "\"" + version + "\"");
        if ("reject".equals(verb)) {
            req.contentType(MediaType.APPLICATION_JSON).content("{\"decisionNote\":\"" + note + "\"}");
        } else if (note != null) {
            req.contentType(MediaType.APPLICATION_JSON).content("{\"decisionNote\":\"" + note + "\"}");
        }
        return call(req, bearer);
    }

    private static UUID idOf(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private static String line(UUID batch, String qty) {
        return "{\"batchId\":\"%s\",\"qtyChange\":\"%s\"}".formatted(batch, qty);
    }

    private static String body(String reason, String note, String... lines) {
        return "{\"reasonCode\":\"%s\",\"note\":\"%s\",\"lines\":[%s]}".formatted(reason, note, String.join(",", lines));
    }

    private List<Integer> parallel(Callable<Integer> one, Callable<Integer> two) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
            Future<Integer> f1 = pool.submit(() -> {
                go.await();
                return one.call();
            });
            Future<Integer> f2 = pool.submit(() -> {
                go.await();
                return two.call();
            });
            go.countDown();
            return List.of(f1.get(), f2.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private BigDecimal decimal(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, BigDecimal.class));
    }

    private BigDecimal qty(SignedUp who, UUID batch) {
        return decimal(who, "select coalesce((select qty from stock_balance where batch_id = '" + batch + "'), 0)");
    }

    private UUID itemOf(SignedUp who, UUID batch) {
        return TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForObject("select item_id from batch where id = ?", UUID.class, batch));
    }

    private void exec(SignedUp who, String sql) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql));
    }

    /** The statement must fail; when {@code message} is set the database's own words must contain it. */
    private void refused(SignedUp who, String sql, String message) {
        var assertion = assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql)))
                .as(sql).isInstanceOf(Exception.class);
        if (message != null) {
            assertion.hasMessageContaining(message);
        }
    }

    /**
     * Company, branches, an open financial year around today, an ADJ number series for the main branch only, two
     * medicines and these batches: B1 10 and B2 5 (main), EXPIRED 3 (expired, still active), BLOCKED 4, EMPTY with no
     * balance row, OB 7 in the second branch.
     */
    private World world(SignedUp who, boolean withSeries) {
        UUID company = Uuids.v7();
        UUID main = Uuids.v7();
        UUID second = Uuids.v7();
        UUID fy = Uuids.v7();
        UUID amox = item(who, "Amoxicillin 250", "AMX250");
        UUID para = item(who, "Paracetamol 500", null);
        World w = new World(main, second, Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    main, who.tenantId(), company);
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    second, who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", fy, who.tenantId(), company, TODAY.minusDays(100),
                    TODAY.plusDays(200), TODAY.minusDays(100));
            if (withSeries) {
                jdbc.update("""
                        insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at,
                                                   updated_at)
                        values (?, ?, ?, 'ADJ', ?, 'ADJ', 6, now(), now())""", Uuids.v7(), who.tenantId(), main, fy);
            }
            return null;
        });
        batch(who, main, amox, w.b1(), "B1", TODAY.plusDays(400), "ACTIVE", "10");
        batch(who, main, para, w.b2(), "B2", TODAY.plusDays(400), "ACTIVE", "5");
        batch(who, main, amox, w.expired(), "EXPIRED", TODAY.minusDays(5), "ACTIVE", "3");
        batch(who, main, para, w.blocked(), "BLOCKED", TODAY.plusDays(400), "BLOCKED", "4");
        batch(who, main, para, w.empty(), "EMPTY", TODAY.plusDays(400), "ACTIVE", null);
        batch(who, second, amox, w.otherBranch(), "OB", TODAY.plusDays(400), "ACTIVE", "7");
        return w;
    }

    private UUID item(SignedUp who, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    /** Qty null = a batch with no stock_balance row at all (nothing ever received). */
    private void batch(SignedUp who, UUID branch, UUID item, UUID id, String batchNo, LocalDate expiry, String status,
            String qty) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost,
                                       status, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, 20, 8, ?, now(), now())""", id, who.tenantId(), branch, item, batchNo,
                    expiry, status);
            if (qty != null) {
                jdbc.update("""
                        insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                        values (?, ?, ?, ?::numeric, now(), now())""", id, who.tenantId(), branch, qty);
            }
            return null;
        });
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
