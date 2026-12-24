package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.inventory.LedgerFixture.Branches;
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
 * Batch details (/inventory/batches/[id]; INV-01, INV-02, INV-20) on PostgreSQL 17: the batch and its twins in other
 * branches, its ledger, block / recall / release across branches with the version check and audit, permissions, the
 * database rule on the reason and another tenant. Synthetic stock only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class BatchDetailIntegrationTest {

    private static final String BASE = "/api/v1/stock/batches/";
    private static final String RECALLS = "/api/v1/stock/batches/recalls";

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

    private record World(UUID main, UUID twin, UUID other) {
    }

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private World world(SignedUp who) {
        LedgerFixture fx = fx();
        Branches br = fx.branches(who);
        UUID item = fx.item(who, "Amoxicillin 250", "AMX250");
        UUID main = fx.stocked(who, br.main(), item, "AM1", "10", "2");
        UUID twin = fx.stocked(who, br.second(), item, "AM1", "4", "2");
        UUID other = fx.stocked(who, br.main(), item, "AM2", "7", "2");
        return new World(main, twin, other);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static MockHttpServletRequestBuilder change(UUID id, String status, String reason, int version) {
        return post(BASE + id + "/status").contentType(MediaType.APPLICATION_JSON).header("If-Match", "\"" + version + "\"")
                .content("{\"status\":\"%s\",\"reason\":\"%s\"}".formatted(status, reason));
    }

    @Test
    void showsTheBatchItsTwinsAndItsLedger() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bd-read", "items-terms");
        World w = world(owner);
        call(get(BASE + w.main()), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.batchNo").value("AM1"))
                .andExpect(jsonPath("$.itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.qty").value("10.0000"))
                .andExpect(jsonPath("$.value").value("20.0000"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.elsewhere.length()").value(1))
                .andExpect(jsonPath("$.elsewhere[0].id").value(w.twin().toString()))
                .andExpect(jsonPath("$.elsewhere[0].branchName").value("Second shop"));
        call(get(BASE + w.main() + "/movements"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].movementType").value("OPENING"))
                .andExpect(jsonPath("$.items[0].qtyChange").value("10.0000"));
        call(get(BASE + w.main() + "/movements?page=5"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + w.main() + "/movements?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_NOT_FOUND"));
    }

    @Test
    void blockRecallAndReleaseApplyToEveryBranchAndAreAudited() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bd-block", "items-terms");
        World w = world(owner);
        call(change(w.main(), "BLOCKED", "  Seal   broken  ", 0), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("BLOCKED"))
                .andExpect(jsonPath("$.blockReason").value("Seal broken"))
                .andExpect(jsonPath("$.elsewhere[0].status").value("BLOCKED"));
        call(get(BASE + w.other()), owner).andExpect(jsonPath("$.status").value("ACTIVE"));

        // stale version, same move twice
        call(change(w.main(), "RECALLED", "Maker notice", 0), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(change(w.main(), "BLOCKED", "Again", 1), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_STATUS_NOT_ALLOWED"));

        call(change(w.main(), "RECALLED", "Maker notice", 1), owner).andExpect(jsonPath("$.status").value("RECALLED"));
        // a recall can only be released, not turned back into a block
        call(change(w.main(), "BLOCKED", "Softer", 2), owner).andExpect(status().isConflict());
        call(change(w.main(), "ACTIVE", "Notice withdrawn", 2), owner).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.blockReason").doesNotExist())
                .andExpect(jsonPath("$.elsewhere[0].status").value("ACTIVE"));
        // no stock moved
        call(get(BASE + w.main()), owner).andExpect(jsonPath("$.qty").value("10.0000"));
        Integer audited = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'BATCH' and entity_id = ?", Integer.class, w.twin().toString()));
        assertThat(audited).isEqualTo(3);
    }

    @Test
    void listsBlockedAndRecalledBatchesAcrossBranches() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bd-list", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "bd-list-b", "items-terms");
        World w = world(owner);
        call(get(RECALLS), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalQty").value("0.0000"));
        call(change(w.main(), "BLOCKED", "Seal broken", 0), owner).andExpect(status().isOk());
        call(change(w.other(), "RECALLED", "Maker notice", 0), owner).andExpect(status().isOk());

        call(get(RECALLS), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalQty").value("21.0000"))
                .andExpect(jsonPath("$.items[0].batchNo").value("AM2"))
                .andExpect(jsonPath("$.items[0].status").value("RECALLED"))
                .andExpect(jsonPath("$.items[0].reason").value("Maker notice"))
                .andExpect(jsonPath("$.items[1].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[2].branchName").value("Second shop"));
        call(get(RECALLS + "?status=BLOCKED"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(RECALLS + "?q=am2"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(RECALLS + "?page=1&size=2"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(RECALLS + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        call(get(RECALLS + "?status=ACTIVE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_STATUS_INVALID"));
        call(get(RECALLS + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound());

        mvc.perform(get(RECALLS)).andExpect(status().isUnauthorized());
        mvc.perform(get(RECALLS).header("Authorization", fx().staffBearer(owner, "BILLING_OPERATOR")))
                .andExpect(status().isForbidden());
        call(get(RECALLS), stranger).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void badRequestsAndTheDatabaseRule() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bd-bad", "items-terms");
        World w = world(owner);
        call(change(w.main(), "GONE", "Seal broken", 0), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_STATUS_INVALID"));
        call(change(w.main(), "BLOCKED", "no", 0), owner).andExpect(status().isBadRequest());
        call(change(w.main(), "BLOCKED", "      ", 0), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_REASON_INVALID"));
        call(post(BASE + w.main() + "/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"BLOCKED\",\"reason\":\"Seal broken\"}"), owner)
                .andExpect(status().is(428));
        // an active batch can't carry a block reason
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update batch set block_reason = 'left over' where id = ?", w.main())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bd-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bd-b", "items-terms");
        World w = world(a);
        mvc.perform(get(BASE + w.main())).andExpect(status().isUnauthorized());

        String pharmacist = fx().staffBearer(a, "PHARMACIST");
        mvc.perform(get(BASE + w.main()).header("Authorization", pharmacist)).andExpect(status().isOk());
        mvc.perform(change(w.main(), "BLOCKED", "Seal broken", 0).header("Authorization", pharmacist))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        String cashier = fx().staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(BASE + w.main()).header("Authorization", cashier)).andExpect(status().isForbidden());
        mvc.perform(get(BASE + w.main() + "/movements").header("Authorization", cashier))
                .andExpect(status().isForbidden());

        call(get(BASE + w.main()), b).andExpect(status().isNotFound());
        call(get(BASE + w.main() + "/movements"), b).andExpect(status().isNotFound());
        call(change(w.main(), "BLOCKED", "Seal broken", 0), b).andExpect(status().isNotFound());
        call(get(BASE + w.main()), a).andExpect(jsonPath("$.status").value("ACTIVE"));
    }
}
