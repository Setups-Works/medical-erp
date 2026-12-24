package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.inventory.domain.ReconciliationView;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Stock reconciliation (INV-12): per batch, the cached {@code stock_balance.qty} against the sum of its ledger
 * movements. A batch with no balance row counts as 0, one with no movements as 0. Drift is always computed live; only
 * the counts of a run are stored. Plain JDBC, bound parameters only.
 */
@Repository
public class ReconciliationStore {

    public record Counts(long batchesChecked, long driftCount) {
    }

    public record DriftRow(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo, UUID branchId,
            String branchName, BigDecimal balanceQty, BigDecimal ledgerQty) {
    }

    public record Run(UUID id, String triggerKind, String status, int batchesChecked, int driftCount,
            Instant startedAt, Instant finishedAt, UUID requestedBy) {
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

    private final NamedParameterJdbcTemplate jdbc;

    ReconciliationStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Counts counts(UUID tenantId, UUID branchId) {
        return jdbc.queryForObject("select count(*) as checked, count(*) filter (where " + DRIFTS + ") as drift"
                + FROM + branch(branchId), scope(tenantId, branchId),
                (rs, n) -> new Counts(rs.getLong("checked"), rs.getLong("drift")));
    }

    public long countRows(UUID tenantId, UUID branchId, ReconciliationView view) {
        Long n = jdbc.queryForObject("select count(*)" + FROM + branch(branchId) + viewFilter(view),
                scope(tenantId, branchId), Long.class);
        return n == null ? 0 : n;
    }

    /** By medicine name, batch number, then id so pages never overlap. */
    public List<DriftRow> rows(UUID tenantId, UUID branchId, ReconciliationView view, int offset, int limit) {
        MapSqlParameterSource p = scope(tenantId, branchId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select b.id, b.item_id, m.code, m.name, b.batch_no, b.branch_id, br.name as branch_name,
                       coalesce(s.qty, 0) as balance_qty, coalesce(l.qty, 0) as ledger_qty""" + FROM
                + branch(branchId) + viewFilter(view)
                + " order by lower(m.name), lower(b.batch_no), b.id offset :offset limit :limit", p,
                (rs, n) -> new DriftRow(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("code"), rs.getString("name"), rs.getString("batch_no"),
                        rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                        rs.getBigDecimal("balance_qty"), rs.getBigDecimal("ledger_qty")));
    }

    // ------------------------------------------------------------------ runs

    public void insertRun(UUID tenantId, UUID id, String triggerKind, String status, Counts counts, Instant startedAt,
            Instant finishedAt, UUID requestedBy) {
        jdbc.update("""
                insert into stock_reconciliation_run (id, tenant_id, trigger_kind, status, batches_checked,
                       drift_count, started_at, finished_at, requested_by, created_at, created_by, updated_at,
                       updated_by)
                values (:id, :tenantId, :trigger, :status, :checked, :drift, :started, :finished, :requestedBy,
                        :finished, :requestedBy, :finished, :requestedBy)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("trigger", triggerKind)
                        .addValue("status", status).addValue("checked", counts.batchesChecked())
                        .addValue("drift", counts.driftCount()).addValue("started", Timestamp.from(startedAt))
                        .addValue("finished", Timestamp.from(finishedAt)).addValue("requestedBy", requestedBy));
    }

    public UUID newRunId() {
        return Uuids.v7();
    }

    public long countRuns(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) from stock_reconciliation_run where tenant_id = :tenantId",
                new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first; ties by id (UUIDv7, time-ordered). */
    public List<Run> runs(UUID tenantId, int offset, int limit) {
        return jdbc.query(RUN_SELECT + " where tenant_id = :tenantId order by started_at desc, id desc "
                + "offset :offset limit :limit", new MapSqlParameterSource("tenantId", tenantId)
                        .addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> run(rs));
    }

    public Optional<Run> latestRun(UUID tenantId) {
        return runs(tenantId, 0, 1).stream().findFirst();
    }

    /**
     * A transaction-scoped advisory lock per tenant: two instances running the nightly job at once do not both check
     * the same tenant. False when another transaction holds it.
     */
    public boolean tryRunLock(UUID tenantId) {
        Boolean ok = jdbc.queryForObject("select pg_try_advisory_xact_lock(hashtext('stock_reconciliation'), "
                + "hashtext(:tenant))", new MapSqlParameterSource("tenant", tenantId.toString()), Boolean.class);
        return Boolean.TRUE.equals(ok);
    }

    /** Tenants the nightly job covers; read as the system (RLS bypassed), see ImportSweeper. */
    public List<UUID> activeTenantIds() {
        return jdbc.getJdbcOperations().query("select id from tenant where status = 'ACTIVE' order by id",
                (rs, n) -> rs.getObject("id", UUID.class));
    }

    private static final String RUN_SELECT = "select id, trigger_kind, status, batches_checked, drift_count, "
            + "started_at, finished_at, requested_by from stock_reconciliation_run";

    private static Run run(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Run(rs.getObject("id", UUID.class), rs.getString("trigger_kind"), rs.getString("status"),
                rs.getInt("batches_checked"), rs.getInt("drift_count"), rs.getTimestamp("started_at").toInstant(),
                rs.getTimestamp("finished_at").toInstant(), rs.getObject("requested_by", UUID.class));
    }

    private static String branch(UUID branchId) {
        return branchId == null ? "" : " and b.branch_id = :branchId";
    }

    private static String viewFilter(ReconciliationView view) {
        return view == ReconciliationView.DRIFT ? " and " + DRIFTS : "";
    }

    private static MapSqlParameterSource scope(UUID tenantId, UUID branchId) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        if (branchId != null) {
            p.addValue("branchId", branchId);
        }
        return p;
    }
}
