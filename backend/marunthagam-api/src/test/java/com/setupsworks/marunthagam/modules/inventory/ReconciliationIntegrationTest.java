package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.inventory.LedgerFixture.Branches;
import com.setupsworks.marunthagam.modules.inventory.api.StockReconciliationFailed;
import com.setupsworks.marunthagam.modules.inventory.service.ReconciliationJob;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Stock reconciliation (/inventory/reconciliation, INV-12) on PostgreSQL 17: drift between stock_balance and the
 * ledger (a changed balance, a missing balance row, a balance with no movements), the live list and summary, manual
 * and nightly runs with their records, audit and event, the insert-only run table, permissions and another tenant.
 * Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
@RecordApplicationEvents
class ReconciliationIntegrationTest {

    private static final String URL = "/api/v1/stock/reconciliation";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    ReconciliationJob job;

    @Autowired
    ApplicationEvents events;

    @MockitoBean
    EmailSender emailSender;

    private record Drift(UUID changed, UUID missingBalance, UUID noMovements) {
    }

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    /**
     * Six batches: two that agree (an untouched one and one with an out movement), and three that drift: "Item C" has a
     * balance of 12 against a ledger of 10 (+2), "Item D" has movements of +4 but no balance row (-4), and, in the
     * second shop, "Item E" holds a balance of 5 with no movements at all (+5). "Item F" has no movements and no
     * balance: equal, not drift.
     */
    private Drift setup(SignedUp who, Branches br) {
        LedgerFixture fx = fx();
        fx.stocked(who, br.main(), fx.item(who, "Item A", "AAA"), "A1", "10", "1");
        UUID b = fx.batch(who, br.main(), fx.item(who, "Item B", "BBB"), "B1", "1", null);
        fx.movement(who, br.main(), b, "10", LedgerFixture.at(LedgerFixture.TODAY.minusDays(3), 10, 0, 0));
        fx.movement(who, br.main(), b, "-3", LedgerFixture.at(LedgerFixture.TODAY.minusDays(1), 10, 0, 0));
        fx.balance(who, br.main(), b, "7");
        UUID c = fx.batch(who, br.main(), fx.item(who, "Item C", "CCC"), "C1", "1", null);
        fx.movement(who, br.main(), c, "10", LedgerFixture.at(LedgerFixture.TODAY.minusDays(1), 10, 0, 0));
        fx.balance(who, br.main(), c, "12");
        UUID d = fx.batch(who, br.main(), fx.item(who, "Item D", "DDD"), "D1", "1", null);
        fx.movement(who, br.main(), d, "4", LedgerFixture.at(LedgerFixture.TODAY.minusDays(1), 10, 0, 0));
        UUID e = fx.batch(who, br.second(), fx.item(who, "Item E", "EEE"), "E1", "1", null);
        fx.balance(who, br.second(), e, "5");
        fx.batch(who, br.main(), fx.item(who, "Item F", "FFF"), "F1", "1", null);
        return new Drift(c, d, e);
    }

    @Test
    void theLiveListShowsOnlyDriftByDefaultAndEverythingOnRequest() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "recdrift", "items-terms");
        Branches br = fx().branches(owner);
        Drift drift = setup(owner, br);

        // Default DRIFT, by medicine name: C (+2), D (-4), E (+5). No run yet: lastRun is null.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.summary.batchesChecked").value(6))
                .andExpect(jsonPath("$.summary.driftCount").value(3)).andExpect(jsonPath("$.summary.lastRunAt").doesNotExist())
                .andExpect(jsonPath("$.summary.lastRunStatus").doesNotExist()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(25)).andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Item C")).andExpect(jsonPath("$.items[0].itemCode").value("CCC"))
                .andExpect(jsonPath("$.items[0].batchId").value(drift.changed().toString())).andExpect(jsonPath("$.items[0].batchNo").value("C1"))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop")).andExpect(jsonPath("$.items[0].balanceQty").value("12.0000"))
                .andExpect(jsonPath("$.items[0].ledgerQty").value("10.0000")).andExpect(jsonPath("$.items[0].difference").value("2.0000"))
                .andExpect(jsonPath("$.items[1].itemName").value("Item D")).andExpect(jsonPath("$.items[1].batchId").value(drift.missingBalance().toString()))
                .andExpect(jsonPath("$.items[1].balanceQty").value("0.0000")).andExpect(jsonPath("$.items[1].ledgerQty").value("4.0000"))
                .andExpect(jsonPath("$.items[1].difference").value("-4.0000"))
                .andExpect(jsonPath("$.items[2].itemName").value("Item E")).andExpect(jsonPath("$.items[2].branchName").value("Second shop"))
                .andExpect(jsonPath("$.items[2].balanceQty").value("5.0000")).andExpect(jsonPath("$.items[2].ledgerQty").value("0.0000"))
                .andExpect(jsonPath("$.items[2].difference").value("5.0000"));

        // ALL lists every batch checked, agreeing ones with a difference of zero.
        call(get(URL + "?view=ALL"), owner).andExpect(jsonPath("$.totalItems").value(6))
                .andExpect(jsonPath("$.items[?(@.itemName == 'Item B')].difference").value("0.0000"))
                .andExpect(jsonPath("$.items[?(@.itemName == 'Item F')].balanceQty").value("0.0000"))
                .andExpect(jsonPath("$.summary.driftCount").value(3));

        // One branch narrows the summary and the list.
        call(get(URL + "?branchId=" + br.second()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.summary.batchesChecked").value(1)).andExpect(jsonPath("$.summary.driftCount").value(1));
        call(get(URL + "?branchId=" + br.main()), owner).andExpect(jsonPath("$.summary.batchesChecked").value(5))
                .andExpect(jsonPath("$.summary.driftCount").value(2));

        // Paging keeps the order; a page past the end is empty.
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Item E")).andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?size=2&page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(3));

        // Validation.
        call(get(URL + "?view=SOME"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(URL + "/runs?size=101"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/runs?page=-1"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void manualRunsAreRecordedAuditedAndListedNewestFirst() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "recrun", "items-terms");
        Branches br = fx().branches(owner);
        setup(owner, br);
        call(get(URL + "/runs"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.size").value(20));

        call(post(URL + "/runs"), owner).andExpect(status().isCreated()).andExpect(jsonPath("$.trigger").value("MANUAL"))
                .andExpect(jsonPath("$.status").value("DRIFT")).andExpect(jsonPath("$.batchesChecked").value(6))
                .andExpect(jsonPath("$.driftCount").value(3)).andExpect(jsonPath("$.requestedBy").value(owner.userId().toString()))
                .andExpect(jsonPath("$.requestedByName").value("Owner recrun")).andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.startedAt").exists()).andExpect(jsonPath("$.finishedAt").exists());
        // The summary now carries the last run; a manual run does not publish the alert event.
        call(get(URL), owner).andExpect(jsonPath("$.summary.lastRunStatus").value("DRIFT"))
                .andExpect(jsonPath("$.summary.lastRunAt").exists());
        assertThat(events.stream(StockReconciliationFailed.class).filter(e -> e.tenantId().equals(owner.tenantId())).count()).isZero();

        // Fix the drift the proper way is an adjustment; here the test makes balance and ledger agree directly.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("update stock_balance set qty = 10 where batch_id in (select id from batch where batch_no = 'C1')");
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) "
                    + "select id, tenant_id, branch_id, 4, now(), now() from batch where batch_no = 'D1'");
            jdbc.update("update stock_balance set qty = 0 where batch_id in (select id from batch where batch_no = 'E1')");
            return null;
        });
        call(get(URL), owner).andExpect(jsonPath("$.summary.driftCount").value(0)).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.summary.lastRunStatus").value("DRIFT")); // last run is the old one
        call(post(URL + "/runs"), owner).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("CLEAN"))
                .andExpect(jsonPath("$.driftCount").value(0)).andExpect(jsonPath("$.batchesChecked").value(6));
        call(get(URL), owner).andExpect(jsonPath("$.summary.lastRunStatus").value("CLEAN"));

        // Newest first, with a page envelope.
        call(get(URL + "/runs"), owner).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].status").value("CLEAN"))
                .andExpect(jsonPath("$.items[1].status").value("DRIFT")).andExpect(jsonPath("$.items[1].driftCount").value(3));
        call(get(URL + "/runs?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].status").value("DRIFT")).andExpect(jsonPath("$.totalPages").value(2));

        // Audited: one entry per run, entity STOCK_RECONCILIATION.
        Integer audits = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'STOCK_RECONCILIATION' and tenant_id = ?", Integer.class,
                owner.tenantId()));
        assertThat(audits).isEqualTo(2);
    }

    @Test
    void theNightlyJobRecordsAScheduledRunAndPublishesTheEventOnDrift() {
        SignedUp t;
        SignedUp clean;
        try {
            t = CrossTenantSupport.signUp(mvc, "recjob", "items-terms");
            clean = CrossTenantSupport.signUp(mvc, "recjobclean", "items-terms");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        LedgerFixture fx = fx();
        setup(t, fx.branches(t));
        Branches cb = fx.branches(clean);
        fx.stocked(clean, cb.main(), fx.item(clean, "Item OK", "OKK"), "K1", "5", "1");

        int checked = job.runAllTenants();

        assertThat(checked).isGreaterThanOrEqualTo(2);
        List<String> row = TenantContext.callAs(t.tenantId(), t.userId(), () -> jdbc.query(
                "select trigger_kind || '/' || status || '/' || drift_count || '/' || batches_checked || '/' || "
                        + "coalesce(requested_by::text, 'none') from stock_reconciliation_run where tenant_id = ?",
                (rs, n) -> rs.getString(1), t.tenantId()));
        assertThat(row).containsExactly("SCHEDULED/DRIFT/3/6/none");
        List<String> cleanRow = TenantContext.callAs(clean.tenantId(), clean.userId(), () -> jdbc.query(
                "select trigger_kind || '/' || status from stock_reconciliation_run where tenant_id = ?",
                (rs, n) -> rs.getString(1), clean.tenantId()));
        assertThat(cleanRow).containsExactly("SCHEDULED/CLEAN");

        // The event only for the tenant with drift, with counts and ids only.
        assertThat(events.stream(StockReconciliationFailed.class).filter(e -> e.tenantId().equals(t.tenantId())).toList())
                .hasSize(1).first().satisfies(e -> {
                    assertThat(e.driftCount()).isEqualTo(3);
                    assertThat(e.batchesChecked()).isEqualTo(6);
                    assertThat(e.runId()).isNotNull();
                });
        assertThat(events.stream(StockReconciliationFailed.class).filter(e -> e.tenantId().equals(clean.tenantId())).count()).isZero();
        // Audited as the tenant, with no person.
        Integer audits = TenantContext.callAs(t.tenantId(), t.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'STOCK_RECONCILIATION' and tenant_id = ? and user_id is null",
                Integer.class, t.tenantId()));
        assertThat(audits).isEqualTo(1);
    }

    @Test
    void theRunTableIsInsertOnlyAndItsRulesAreEnforcedByTheDatabase() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "recdb", "items-terms");
        call(post(URL + "/runs"), owner).andExpect(status().isCreated());
        String insert = """
                insert into stock_reconciliation_run (id, tenant_id, trigger_kind, status, batches_checked, drift_count,
                       started_at, finished_at, requested_by, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, now(), now() + interval '1 second', ?, now(), now())""";
        UUID tenant = owner.tenantId();
        UUID user = owner.userId();
        // Valid shapes are accepted.
        TenantContext.callAs(tenant, user, () -> jdbc.update(insert, UUID.randomUUID(), tenant, "SCHEDULED", "DRIFT", 5, 2, null));
        // Wrong trigger, wrong status, drift above checked, status not matching the count, and a manual run with nobody.
        Object[][] bad = { { "NIGHTLY", "CLEAN", 1, 0, null }, { "SCHEDULED", "OK", 1, 0, null },
                { "SCHEDULED", "DRIFT", 1, 2, null }, { "SCHEDULED", "CLEAN", 3, 1, null }, { "SCHEDULED", "DRIFT", 3, 0, null },
                { "MANUAL", "CLEAN", 1, 0, null }, { "SCHEDULED", "CLEAN", 1, 0, user }, { "SCHEDULED", "CLEAN", -1, 0, null } };
        for (Object[] b : bad) {
            assertThatThrownBy(() -> TenantContext.callAs(tenant, user, () -> jdbc.update(insert, UUID.randomUUID(), tenant,
                    b[0], b[1], b[2], b[3], b[4]))).isInstanceOf(DataIntegrityViolationException.class);
        }
        assertThatThrownBy(() -> TenantContext.callAs(tenant, user, () -> jdbc.update(
                "insert into stock_reconciliation_run (id, tenant_id, trigger_kind, status, batches_checked, drift_count, "
                        + "started_at, finished_at, created_at, updated_at) values (?, ?, 'SCHEDULED', 'CLEAN', 0, 0, now(), "
                        + "now() - interval '1 second', now(), now())", UUID.randomUUID(), tenant)))
                .isInstanceOf(DataIntegrityViolationException.class); // finished before it started
        // History is never changed or removed.
        assertThatThrownBy(() -> TenantContext.callAs(tenant, user, () -> jdbc.update(
                "update stock_reconciliation_run set drift_count = 0 where tenant_id = ?", tenant)))
                .hasMessageContaining("insert-only");
        assertThatThrownBy(() -> TenantContext.callAs(tenant, user, () -> jdbc.update(
                "delete from stock_reconciliation_run where tenant_id = ?", tenant))).hasMessageContaining("insert-only");
    }

    @Test
    void permissionsPerRole() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "recperm", "items-terms");
        LedgerFixture fx = fx();
        Branches br = fx.branches(owner);
        setup(owner, br);

        // inventory.reconciliation.view: OW BM IM. Not the pharmacist, accountant or billing operator.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER" }) {
            String bearer = fx.staffBearer(owner, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.summary.driftCount").value(3));
            mvc.perform(get(URL + "/runs").header("Authorization", bearer)).andExpect(status().isOk());
        }
        for (String role : new String[] { "PHARMACIST", "ACCOUNTANT", "BILLING_OPERATOR" }) {
            String bearer = fx.staffBearer(owner, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(URL + "/runs").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(URL + "/runs").header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        // inventory.reconciliation.run: OW IM only. The branch manager can look but not run.
        mvc.perform(post(URL + "/runs").header("Authorization", fx.staffBearer(owner, "BRANCH_MANAGER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(URL + "/runs").header("Authorization", fx.staffBearer(owner, "INVENTORY_MANAGER")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.requestedByName").value("Staff INVENTORY_MANAGER"));
        call(get(URL + "/runs"), owner).andExpect(jsonPath("$.totalItems").value(1)); // the forbidden attempts recorded nothing
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL + "/runs")).andExpect(status().isUnauthorized());
    }

    @Test
    void anotherTenantsStockAndRunsAreInvisible() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "reca", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "recb", "items-terms");
        LedgerFixture fx = fx();
        Branches ba = fx.branches(a);
        Branches bb = fx.branches(b);
        setup(a, ba);
        fx.stocked(b, bb.main(), fx.item(b, "Item OK", "OKK"), "K1", "5", "1");
        call(post(URL + "/runs"), a).andExpect(status().isCreated());

        // B sees no drift, no runs, and its own run counts only its own batches.
        call(get(URL), b).andExpect(jsonPath("$.summary.batchesChecked").value(1)).andExpect(jsonPath("$.summary.driftCount").value(0))
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.summary.lastRunAt").doesNotExist());
        call(get(URL + "?view=ALL"), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].itemName").value("Item OK"));
        call(get(URL + "/runs"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(post(URL + "/runs"), b).andExpect(status().isCreated()).andExpect(jsonPath("$.batchesChecked").value(1))
                .andExpect(jsonPath("$.status").value("CLEAN"));
        // A's branch is "not found" for B, never "forbidden"; A's history is untouched by B's run.
        call(get(URL + "?branchId=" + ba.main()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(URL + "/runs"), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].status").value("DRIFT"));
        call(get(URL), a).andExpect(jsonPath("$.summary.driftCount").value(3));
    }
}
