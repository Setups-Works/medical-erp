package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.dto.request.ReconciliationView;

import org.springframework.stereotype.Repository;

/**
 * Stock reconciliation (INV-12): per batch, the cached {@code stock_balance.qty} against the sum of its ledger
 * movements. A batch with no balance row counts as 0, one with no movements as 0. Drift is always computed live; only
 * the counts of a run are stored.
 */
@Repository
public class ReconciliationQueries {

    public record Counts(long batchesChecked, long driftCount) {
    }

    public record DriftRow(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo, UUID branchId,
            String branchName, BigDecimal balanceQty, BigDecimal ledgerQty) {
    }

    private static final String FROM = """
              from batch b
              join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
              join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
              left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
              left join (select batch_id, sum(qty_change) as qty
                           from inventory_movement where tenant_id = :tenantId group by batch_id) l
                     on l.batch_id = b.id
             where b.tenant_id = :tenantId""";

    private static final String DRIFTS = "coalesce(s.qty, 0) <> coalesce(l.qty, 0)";

    private final NativeSql db;

    ReconciliationQueries(NativeSql db) {
        this.db = db;
    }

    public Counts counts(UUID tenantId, UUID branchId) {
        return db.one("select count(*) as checked, count(*) filter (where " + DRIFTS + ") as drift"
                + FROM + branch(branchId), scope(tenantId, branchId),
                row -> new Counts(row.count("checked"), row.count("drift")));
    }

    public long countRows(UUID tenantId, UUID branchId, ReconciliationView view) {
        return db.count("select count(*)" + FROM + branch(branchId) + viewFilter(view),
                scope(tenantId, branchId));
    }

    /** By medicine name, batch number, then id so pages never overlap. */
    public List<DriftRow> rows(UUID tenantId, UUID branchId, ReconciliationView view, int offset, int limit) {
        SqlValues p = scope(tenantId, branchId).and("offset", offset).and("limit", limit);
        return db.list("""
                select b.id, b.item_id, m.code, m.name, b.batch_no, b.branch_id, br.name as branch_name,
                       coalesce(s.qty, 0) as balance_qty, coalesce(l.qty, 0) as ledger_qty""" + FROM
                + branch(branchId) + viewFilter(view)
                + " order by lower(m.name), lower(b.batch_no), b.id offset :offset limit :limit", p,
                row -> new DriftRow(row.uuid("id"), row.uuid("item_id"),
                        row.text("code"), row.text("name"), row.text("batch_no"),
                        row.uuid("branch_id"), row.text("branch_name"),
                        row.decimal("balance_qty"), row.decimal("ledger_qty")));
    }

    // ------------------------------------------------------------------ runs

    /**
     * A transaction-scoped advisory lock per tenant: two instances running the nightly job at once do not both check
     * the same tenant. False when another transaction holds it.
     */
    public boolean tryRunLock(UUID tenantId) {
        return db.test("select pg_try_advisory_xact_lock(hashtext('stock_reconciliation'), "
                + "hashtext(:tenant))", SqlValues.of("tenant", tenantId.toString()));
    }

    /** Tenants the nightly job covers; read as the system (RLS bypassed), see ImportSweeper. */
    public List<UUID> activeTenantIds() {
        return db.list("select id from tenant where status = 'ACTIVE' order by id", SqlValues.none(),
                row -> row.uuid("id"));
    }

    private static String branch(UUID branchId) {
        return branchId == null ? "" : " and b.branch_id = :branchId";
    }

    private static String viewFilter(ReconciliationView view) {
        return view == ReconciliationView.DRIFT ? " and " + DRIFTS : "";
    }

    private static SqlValues scope(UUID tenantId, UUID branchId) {
        SqlValues p = SqlValues.of("tenantId", tenantId);
        if (branchId != null) {
            p.and("branchId", branchId);
        }
        return p;
    }
}
