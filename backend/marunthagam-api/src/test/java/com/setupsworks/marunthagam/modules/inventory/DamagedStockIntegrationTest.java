package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Damage management (/inventory/damaged; MKT-04) on PostgreSQL 17: only approved damage adjustments count, breakage
 * claims that are still alive reduce what is left to claim, filters, totals, permissions and another tenant.
 * Synthetic stock only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class DamagedStockIntegrationTest {

    private static final String BASE = "/api/v1/stock/damaged";
    private static final LocalDate TODAY = LedgerFixture.TODAY;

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

    private record World(Branches br, UUID company, UUID fy, UUID item, UUID amox, UUID para, UUID second) {
    }

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private World world(SignedUp who) {
        LedgerFixture fx = fx();
        Branches br = fx.branches(who);
        UUID company = TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForObject("select company_id from branch where id = ?", UUID.class, br.main()));
        UUID fy = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                            created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, now(), now())""", fy, who.tenantId(), company, TODAY.minusDays(100),
                TODAY.plusDays(200), TODAY.minusDays(100)));
        UUID amoxItem = fx.item(who, "Amoxicillin 250", "AMX250");
        UUID paraItem = fx.item(who, "Paracetamol 500", "PCM500");
        UUID amox = fx.stocked(who, br.main(), amoxItem, "AM1", "10", "2");
        UUID para = fx.stocked(who, br.main(), paraItem, "PA1", "8", null);
        UUID second = fx.stocked(who, br.second(), amoxItem, "AM1", "6", "2");
        return new World(br, company, fy, amoxItem, amox, para, second);
    }

    /** A decided stock adjustment with one line per (batch, quantity taken out). */
    private UUID adjustment(SignedUp who, World w, UUID branch, String reason, String status, String docNo,
            Object... batchAndQty) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            boolean decided = !"PENDING_APPROVAL".equals(status);
            jdbc.update("""
                    insert into stock_adjustment (id, tenant_id, branch_id, fy_id, doc_no, status, reason_code, note,
                                                  decided_by, decided_at, decision_note, created_at, created_by,
                                                  updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, 'Synthetic adjustment', ?, ?, ?, now(), ?, now())""", id,
                    who.tenantId(), branch, w.fy(), docNo, status, reason, decided ? Uuids.v7() : null,
                    decided ? java.sql.Timestamp.from(java.time.Instant.now()) : null,
                    "REJECTED".equals(status) ? "Not damaged" : null, who.userId());
            for (int i = 0; i < batchAndQty.length; i += 2) {
                UUID batch = (UUID) batchAndQty[i];
                String qty = (String) batchAndQty[i + 1];
                String[] meta = jdbc.queryForObject("select m.name, b.batch_no from batch b join item m on m.id = b.item_id"
                        + " where b.id = ?",
                        (rs, n) -> new String[] { rs.getString(1), rs.getString(2) }, batch);
                jdbc.update("""
                        insert into stock_adjustment_line (id, tenant_id, branch_id, adjustment_id, line_no, batch_id,
                                                           item_id, item_name, batch_no, qty_change, created_at,
                                                           updated_at)
                        select ?, ?, ?, ?, ?, b.id, b.item_id, ?, ?, -?::numeric, now(), now()
                          from batch b where b.id = ?""", Uuids.v7(), who.tenantId(), branch, id, i / 2 + 1, meta[0],
                        meta[1], qty, batch);
            }
            if ("DAMAGE".equals(reason) && "APPROVED".equals(status)) {
                // What approving through the API writes (see approvingADamageAdjustment...).
                jdbc.update("""
                        insert into damaged_stock_movement (id, tenant_id, branch_id, batch_id, qty_change, kind, source_id, source_line_id, occurred_at)
                        select gen_random_uuid(), tenant_id, branch_id, batch_id, -qty_change, 'WRITTEN_OFF', adjustment_id, id, now()
                          from stock_adjustment_line where adjustment_id = ?""", id);
                jdbc.update("""
                        insert into damaged_stock_balance as d (batch_id, tenant_id, branch_id, qty, updated_at)
                        select batch_id, tenant_id, branch_id, -qty_change, now() from stock_adjustment_line where adjustment_id = ?
                        on conflict (batch_id) do update set qty = d.qty + excluded.qty""", id);
            }
            return null;
        });
        return id;
    }

    private void claim(SignedUp who, World w, UUID branch, String type, String status, String docNo, UUID item,
            String batchNo, String qty) {
        UUID party = Uuids.v7();
        UUID claim = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                    values (?, ?, 'SUPPLIER', ?, true, now(), now())""", party, who.tenantId(), "Supplier " + docNo);
            // A rejected or cancelled claim needs its close fields; the others none of them.
            boolean closed = "REJECTED".equals(status) || "CANCELLED".equals(status);
            jdbc.update("""
                    insert into supplier_claim (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, claim_type,
                                                status, claimed_total, submitted_at, closed_at, close_reason,
                                                created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, 10, ?, ?, ?, now(), now())""", claim, who.tenantId(), branch,
                    w.fy(), docNo, TODAY, party, type, status,
                    "OPEN".equals(status) || "CANCELLED".equals(status) ? null
                            : java.sql.Timestamp.from(java.time.Instant.now()),
                    closed ? java.sql.Timestamp.from(java.time.Instant.now()) : null, closed ? "Declined" : null);
            jdbc.update("""
                    insert into supplier_claim_line (id, tenant_id, claim_id, line_no, item_id, batch_no, expiry_date,
                                                     qty, rate, amount, created_at, updated_at)
                    values (?, ?, ?, 1, ?, ?, ?, ?::numeric, 2, 10, now(), now())""", Uuids.v7(), who.tenantId(), claim,
                    item, batchNo, TODAY.plusDays(365), qty);
            return null;
        });
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    @Test
    void listsDamagedBatchesAgainstBreakageClaims() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dm-list", "items-terms");
        World w = world(owner);
        // Damage counts once approved, summed per batch; the other reasons, a pending and a rejected one do not.
        adjustment(owner, w, w.br().main(), "DAMAGE", "APPROVED", "ADJ-1", w.amox(), "3", w.para(), "2");
        adjustment(owner, w, w.br().main(), "DAMAGE", "APPROVED", "ADJ-2", w.amox(), "1");
        adjustment(owner, w, w.br().main(), "THEFT", "APPROVED", "ADJ-3", w.para(), "1");
        adjustment(owner, w, w.br().main(), "DAMAGE", "PENDING_APPROVAL", "ADJ-4", w.para(), "1");
        adjustment(owner, w, w.br().main(), "DAMAGE", "REJECTED", "ADJ-5", w.para(), "1");
        adjustment(owner, w, w.br().second(), "DAMAGE", "APPROVED", "ADJ-6", w.second(), "2");
        // A live breakage claim covers 3 of the 4 Amoxicillin; a rejected one and an expiry claim cover nothing.
        claim(owner, w, w.br().main(), "BREAKAGE", "OPEN", "CLM-1", w.item(), "AM1", "3");
        claim(owner, w, w.br().main(), "BREAKAGE", "REJECTED", "CLM-2", w.item(), "AM1", "1");
        claim(owner, w, w.br().main(), "EXPIRY", "OPEN", "CLM-3", w.item(), "AM1", "1");

        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.totals.damagedQty").value("8.0000"))
                .andExpect(jsonPath("$.totals.unclaimedQty").value("5.0000"))
                // 4 x 2 (main amox) + 2 x 2 (second amox) = 12; paracetamol has no cost, so adds nothing here.
                .andExpect(jsonPath("$.totals.value").value("12.0000"));
        call(get(BASE + "?q=amox&branchId=" + w.br().main()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].batchNo").value("AM1"))
                .andExpect(jsonPath("$.items[0].damagedQty").value("4.0000"))
                .andExpect(jsonPath("$.items[0].claimedQty").value("3.0000"))
                .andExpect(jsonPath("$.items[0].unclaimedQty").value("1.0000"))
                .andExpect(jsonPath("$.items[0].itemId").value(w.item().toString()))
                .andExpect(jsonPath("$.items[0].branchId").value(w.br().main().toString()))
                .andExpect(jsonPath("$.items[0].expiryDate").value(TODAY.plusDays(365).toString()))
                .andExpect(jsonPath("$.items[0].unitCost").value("2.0000"))
                .andExpect(jsonPath("$.items[0].value").value("8.0000"));
        call(get(BASE + "?q=pcm"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].damagedQty").value("2.0000"))
                .andExpect(jsonPath("$.items[0].unitCost").doesNotExist())
                .andExpect(jsonPath("$.items[0].value").doesNotExist());
        // UNCLAIMED hides the batch whose damage is fully claimed: cover the second shop's Amoxicillin too.
        claim(owner, w, w.br().second(), "BREAKAGE", "SUBMITTED", "CLM-4", w.item(), "AM1", "2");
        call(get(BASE + "?view=UNCLAIMED"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totals.unclaimedQty").value("3.0000"));
        call(get(BASE + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get(BASE + "?page=9"), owner).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void checksTheQueryAndPermissionsAndKeepsTenantsApart() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "dm-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "dm-b", "items-terms");
        World w = world(a);
        adjustment(a, w, w.br().main(), "DAMAGE", "APPROVED", "ADJ-1", w.amox(), "3");

        call(get(BASE + "?q=a"), a).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        call(get(BASE + "?size=0"), a).andExpect(status().isBadRequest());
        call(get(BASE + "?view=SOME"), a).andExpect(status().isBadRequest());
        call(get(BASE + "?branchId=" + UUID.randomUUID()), a).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        String pharmacist = fx().staffBearer(a, "PHARMACIST");
        mvc.perform(get(BASE).header("Authorization", pharmacist)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
        String cashier = fx().staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(BASE).header("Authorization", cashier)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));

        // Another tenant sees none of it, and cannot even name the branch.
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totals.damagedQty").value("0.0000"));
        call(get(BASE + "?branchId=" + w.br().main()), b).andExpect(status().isNotFound());
    }

    private static MockHttpServletRequestBuilder move(UUID batch, String action, String qty, String key) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/stock/damaged/{batchId}/moves", batch)
                .contentType("application/json").header("Idempotency-Key", key)
                .content("{\"action\":\"%s\",\"qty\":\"%s\",\"note\":\"Checked again\"}".formatted(action, qty));
    }

    private String text(SignedUp who, String sql, UUID id) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, String.class, id));
    }

    @Test
    void damagedGoodsGoBackOnTheShelfOrAreThrownAwayOnceAndNeverMoreThanThereAre() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dm-move", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "dm-move-b", "items-terms");
        World w = world(owner);
        adjustment(owner, w, w.br().main(), "DAMAGE", "APPROVED", "ADJ-1", w.amox(), "4");
        String key = UUID.randomUUID().toString();
        for (int i = 0; i < 2; i++) { // the same request twice moves the goods once
            call(move(w.amox(), "PUT_BACK", "1", key), owner).andExpect(status().isOk()).andExpect(jsonPath("$.damagedQty").value("3.0000"));
        }
        assertThat(text(owner, "select qty::text from stock_balance where batch_id = ?", w.amox())).isEqualTo("11.0000");
        assertThat(text(owner, "select sum(qty_change)::text from inventory_movement where batch_id = ?", w.amox())).isEqualTo("11.0000");
        call(move(w.amox(), "THROWN_AWAY", "2.5", UUID.randomUUID().toString()), owner).andExpect(jsonPath("$.damagedQty").value("0.5000"));
        call(get(BASE), owner).andExpect(jsonPath("$.items[0].damagedQty").value("0.5000"));
        call(move(w.amox(), "THROWN_AWAY", "1", UUID.randomUUID().toString()), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_DAMAGED_NOT_ENOUGH"));
        call(move(w.amox(), "THROWN_AWAY", "0", UUID.randomUUID().toString()), owner).andExpect(status().isBadRequest());
        // An expired batch can't go back on the shelf, and the refusal moves nothing.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update batch set expiry_date = ?, mfg_date = null where id = ?", TODAY.minusDays(1), w.amox()));
        call(move(w.amox(), "PUT_BACK", "0.5", UUID.randomUUID().toString()), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_DAMAGED_PUT_BACK_REFUSED"));
        assertThat(text(owner, "select qty::text from damaged_stock_balance where batch_id = ?", w.amox())).isEqualTo("0.5000");
        assertThat(text(owner, "select count(*)::text from audit_log where entity_type = 'BATCH' and entity_id = ?::text", w.amox())).isEqualTo("2");

        call(move(w.amox(), "THROWN_AWAY", "0.5", UUID.randomUUID().toString()), other).andExpect(status().isNotFound());
        mvc.perform(move(w.amox(), "THROWN_AWAY", "0.5", UUID.randomUUID().toString()).header("Authorization", fx().staffBearer(owner, "PHARMACIST")))
                .andExpect(status().isForbidden());
    }

    @Test
    void theLedgerIsInsertOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dm-ledger", "items-terms");
        World w = world(owner);
        adjustment(owner, w, w.br().main(), "DAMAGE", "APPROVED", "ADJ-1", w.amox(), "4");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update damaged_stock_movement set qty_change = 9 where batch_id = ?", w.amox()))).hasMessageContaining("insert-only");
    }
}
