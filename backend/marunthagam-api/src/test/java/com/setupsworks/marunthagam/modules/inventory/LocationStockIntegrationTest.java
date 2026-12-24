package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Stock by location (MKT-06) on PostgreSQL 17: the split of a branch's stock over its warehouses, moves between them
 * (ledger rows that cancel out, branch balance untouched), every refusal, Idempotency-Key replays, permissions and
 * another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class LocationStockIntegrationTest {

    private static final String LOCATIONS = "/api/v1/stock/locations";
    private static final String MOVES = "/api/v1/stock/location-moves";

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

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private UUID warehouse(SignedUp who, UUID branch, String code, String name, boolean cold, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into warehouse (id, tenant_id, branch_id, code, name, cold_room, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), branch, code, name, cold, active));
        return id;
    }

    private static String move(UUID batch, UUID from, UUID to, String qty) {
        return """
                {"batchId":"%s","fromWarehouseId":%s,"toWarehouseId":%s,"qty":"%s"}""".formatted(batch, q(from), q(to), qty);
    }

    private static String q(UUID id) {
        return id == null ? "null" : "\"" + id + "\"";
    }

    private ResultActions doMove(String bearer, String body, String key) throws Exception {
        var req = post(MOVES).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (key != null) {
            req.header("Idempotency-Key", key);
        }
        return mvc.perform(req);
    }

    private BigDecimal ledgerTotal(SignedUp who, UUID batch) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select coalesce(sum(qty_change), 0) from inventory_movement where batch_id = ?", BigDecimal.class, batch));
    }

    private BigDecimal balance(SignedUp who, UUID batch) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select qty from stock_balance where batch_id = ?", BigDecimal.class, batch));
    }

    @Test
    void stockStartsUnassignedAndAMoveSplitsItWithoutChangingTheBranchTotal() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "locmove", "items-terms");
        LedgerFixture fx = fx();
        LedgerFixture.Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Insulin Glargine", "INS1");
        UUID batch = fx.stocked(owner, br.main(), item, "B1", "10", "5");
        UUID godown = warehouse(owner, br.main(), "GODOWN", "Godown", false, true);
        UUID cold = warehouse(owner, br.main(), "COLD", "Cold room", true, true);

        mvc.perform(get(LOCATIONS).param("branchId", br.main().toString()).header("Authorization", owner.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].warehouseId").doesNotExist())
                .andExpect(jsonPath("$.items[0].qty").value("10.0000"))
                .andExpect(jsonPath("$.totals.length()").value(1));

        doMove(owner.bearer(), move(batch, null, cold, "4"), "move-key-0001").andExpect(status().isCreated())
                .andExpect(jsonPath("$.qty").value("4.0000")).andExpect(jsonPath("$.batchNo").value("B1"))
                .andExpect(header().doesNotExist("Idempotent-Replayed"));
        doMove(owner.bearer(), move(batch, cold, godown, "1.5"), null).andExpect(status().isCreated());

        // 10 = 6 not assigned + 2.5 cold room + 1.5 godown; the branch balance and the ledger total did not move.
        mvc.perform(get(LOCATIONS).param("branchId", br.main().toString()).header("Authorization", owner.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.totals.length()").value(3))
                .andExpect(jsonPath("$.items[?(@.warehouseCode=='COLD')].qty").value("2.5000"))
                .andExpect(jsonPath("$.items[?(@.warehouseCode=='GODOWN')].qty").value("1.5000"))
                .andExpect(jsonPath("$.items[?(@.warehouseCode=='COLD')].coldRoom").value(true));
        mvc.perform(get(LOCATIONS).param("unassigned", "true").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].qty").value("6.0000"));
        mvc.perform(get(LOCATIONS).param("warehouseId", godown.toString()).header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].qty").value("1.5000"));
        assertThat(balance(owner, batch)).isEqualByComparingTo("10");
        assertThat(ledgerTotal(owner, batch)).isEqualByComparingTo("10");
    }

    @Test
    void aLocationNeverGoesBelowZeroAndARefusedMoveWritesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "locneg", "items-terms");
        LedgerFixture fx = fx();
        LedgerFixture.Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Vaccine", "VAC1");
        UUID batch = fx.stocked(owner, br.main(), item, "V1", "5", "5");
        UUID cold = warehouse(owner, br.main(), "COLD", "Cold room", true, true);
        doMove(owner.bearer(), move(batch, null, cold, "3"), null).andExpect(status().isCreated());

        doMove(owner.bearer(), move(batch, cold, null, "3.0001"), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_LOCATION_INSUFFICIENT"));
        doMove(owner.bearer(), move(batch, null, cold, "2.5"), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_LOCATION_INSUFFICIENT"));
        Integer moves = TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.queryForObject("select count(*) from stock_location_move", Integer.class));
        assertThat(moves).isEqualTo(1);
        assertThat(ledgerTotal(owner, batch)).isEqualByComparingTo("5");
    }

    @Test
    void everyOtherRuleIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "locrules", "items-terms");
        LedgerFixture fx = fx();
        LedgerFixture.Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Syrup", "SYR1");
        UUID batch = fx.stocked(owner, br.main(), item, "S1", "10", "5");
        UUID cold = warehouse(owner, br.main(), "COLD", "Cold room", true, true);
        UUID closed = warehouse(owner, br.main(), "OLD", "Old godown", false, false);
        UUID elsewhere = warehouse(owner, br.second(), "OTHER", "Other shop godown", false, true);

        doMove(owner.bearer(), move(batch, cold, cold, "1"), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_LOCATION_SAME"));
        doMove(owner.bearer(), move(batch, null, null, "1"), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_LOCATION_SAME"));
        doMove(owner.bearer(), move(batch, null, elsewhere, "1"), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_LOCATION_OTHER_BRANCH"));
        doMove(owner.bearer(), move(batch, null, closed, "1"), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_LOCATION_INACTIVE"));
        doMove(owner.bearer(), move(batch, null, Uuids.v7(), "1"), null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_LOCATION_NOT_FOUND"));
        doMove(owner.bearer(), move(Uuids.v7(), null, cold, "1"), null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_NOT_FOUND"));
        for (String bad : new String[] { "0", "0.0000", "-1", "abc", "1.23456", "" }) {
            doMove(owner.bearer(), move(batch, null, cold, bad), null).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        }
        doMove(owner.bearer(), move(batch, null, cold, "1").replace("}", ",\"note\":\"ab\"}"), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        // A closed godown can still be emptied: moving OUT of an inactive warehouse is allowed.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                update warehouse set is_active = true where id = ?""", closed));
        doMove(owner.bearer(), move(batch, null, closed, "2"), null).andExpect(status().isCreated());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                update warehouse set is_active = false where id = ?""", closed));
        doMove(owner.bearer(), move(batch, closed, null, "2"), null).andExpect(status().isCreated());
    }

    @Test
    void theSameIdempotencyKeyReturnsTheOriginalAndADifferentRequestIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "lockey", "items-terms");
        LedgerFixture fx = fx();
        LedgerFixture.Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Drops", "DRP1");
        UUID batch = fx.stocked(owner, br.main(), item, "D1", "10", "5");
        UUID cold = warehouse(owner, br.main(), "COLD", "Cold room", true, true);

        String first = doMove(owner.bearer(), move(batch, null, cold, "2"), "same-key-0001").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        doMove(owner.bearer(), move(batch, null, cold, "2"), "same-key-0001").andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(com.jayway.jsonpath.JsonPath.<String>read(first, "$.id")));
        doMove(owner.bearer(), move(batch, null, cold, "3"), "same-key-0001").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_IDEMPOTENCY_KEY_REUSED"));
        assertThat(ledgerTotal(owner, batch)).isEqualByComparingTo("10");
        mvc.perform(get(LOCATIONS).param("warehouseId", cold.toString()).header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.items[0].qty").value("2.0000"));
    }

    @Test
    void permissionsAndAnotherTenantsDataAreRespected() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "locperm", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "locother", "items-terms");
        LedgerFixture fx = fx();
        LedgerFixture.Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Tablet", "TAB1");
        UUID batch = fx.stocked(owner, br.main(), item, "T1", "10", "5");
        UUID cold = warehouse(owner, br.main(), "COLD", "Cold room", true, true);
        String pharmacist = fx.staffBearer(owner, "PHARMACIST");

        // A pharmacist can look, not move.
        mvc.perform(get(LOCATIONS).header("Authorization", pharmacist)).andExpect(status().isOk());
        doMove(pharmacist, move(batch, null, cold, "1"), null).andExpect(status().isForbidden());
        mvc.perform(get(LOCATIONS)).andExpect(status().isUnauthorized());

        // Another tenant sees none of it and cannot move it: the batch is "not found", never "forbidden".
        mvc.perform(get(LOCATIONS).header("Authorization", other.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(LOCATIONS).param("branchId", br.main().toString()).header("Authorization", other.bearer()))
                .andExpect(status().isNotFound());
        doMove(other.bearer(), move(batch, null, cold, "1"), null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_NOT_FOUND"));
        assertThat(ledgerTotal(owner, batch)).isEqualByComparingTo("10");
    }

    @Test
    void theMoveDocumentAndItsLedgerRowsCannotBeChangedAfterwards() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "locfrozen", "items-terms");
        LedgerFixture fx = fx();
        LedgerFixture.Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Cream", "CRM1");
        UUID batch = fx.stocked(owner, br.main(), item, "C1", "10", "5");
        UUID cold = warehouse(owner, br.main(), "COLD", "Cold room", true, true);
        doMove(owner.bearer(), move(batch, null, cold, "1"), null).andExpect(status().isCreated());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("update stock_location_move set qty = 9"))
                    .hasMessageContaining("insert-only");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("delete from stock_location_move"))
                    .hasMessageContaining("insert-only");
            return null;
        });
    }
}
