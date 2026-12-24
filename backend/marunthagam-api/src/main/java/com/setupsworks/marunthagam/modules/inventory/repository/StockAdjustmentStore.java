package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Stock adjustments (INV-07): plain JDBC under the caller's RLS tenant, filtering on {@code tenant_id} as well. Every
 * value is a bound parameter; only fixed clause text is joined. This store also writes the ledger rows an approval
 * produces ({@link #insertMovement}) and the balance cache ({@link #setBalance}); the service calls them in the same
 * transaction. The {@code item}, {@code branch} and {@code financial_year} tables are read directly (names, existence),
 * as the rest of this module does.
 */
@Repository
public class StockAdjustmentStore {

    public record Reason(String code, String label, String direction, int sortOrder) {
    }

    /** A header with the names the views need. {@code lineCount} counts its lines. */
    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, String status,
            String reasonCode, String reasonLabel, String note, UUID createdBy, Instant createdAt, UUID decidedBy,
            Instant decidedAt, String decisionNote, String requestHash, long lineCount, Instant updatedAt,
            long version) {
    }

    public record Line(UUID id, int lineNo, UUID batchId, UUID itemId, String itemCode, String itemName,
            String batchNo, LocalDate expiryDate, BigDecimal mrp, BigDecimal qtyChange, BigDecimal qtyBefore,
            BigDecimal qtyAfter) {
    }

    /** What a new line needs from its batch: where it is, what it is called, and how much is on hand now. */
    public record BatchInfo(UUID id, UUID branchId, UUID itemId, String itemCode, String itemName, String batchNo,
            String status, LocalDate expiryDate, BigDecimal qty) {
    }

    /** A batch whose balance row is locked: its quantity on hand cannot change until the transaction ends. */
    public record LockedBatch(UUID id, String batchNo, String status, LocalDate expiryDate, BigDecimal qty) {
    }

    public record NewLine(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo,
            BigDecimal qtyChange) {
    }

    public record Page(List<Header> rows, long total) {
    }

    private static final String HEADER_SELECT = """
            select a.id, a.branch_id, br.name as branch_name, a.fy_id, a.doc_no, a.status, a.reason_code,
                   r.label as reason_label, a.note, a.created_by, a.created_at, a.decided_by, a.decided_at,
                   a.decision_note, a.request_hash, a.updated_at, a.version,
                   (select count(*) from stock_adjustment_line l where l.tenant_id = a.tenant_id
                       and l.adjustment_id = a.id) as line_count
              from stock_adjustment a
              join branch br on br.tenant_id = a.tenant_id and br.id = a.branch_id
              join stock_adjustment_reason r on r.code = a.reason_code
             where a.tenant_id = :tenantId""";

    private static final RowMapper<Header> HEADER = (rs, n) -> new Header(rs.getObject("id", UUID.class),
            rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getObject("fy_id", UUID.class),
            rs.getString("doc_no"), rs.getString("status"), rs.getString("reason_code"),
            rs.getString("reason_label"), rs.getString("note"), rs.getObject("created_by", UUID.class),
            instant(rs, "created_at"), rs.getObject("decided_by", UUID.class), instant(rs, "decided_at"),
            rs.getString("decision_note"), rs.getString("request_hash"), rs.getLong("line_count"),
            instant(rs, "updated_at"), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    StockAdjustmentStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ reasons, lookups

    /** Active reasons in their display order; the list is the same for every tenant. */
    public List<Reason> activeReasons() {
        return jdbc.query("select code, label, direction, sort_order from stock_adjustment_reason "
                + "where is_active order by sort_order, code", new MapSqlParameterSource(),
                (rs, n) -> new Reason(rs.getString("code"), rs.getString("label"), rs.getString("direction"),
                        rs.getInt("sort_order")));
    }

    public Optional<Reason> activeReason(String code) {
        return jdbc.query("select code, label, direction, sort_order from stock_adjustment_reason "
                + "where is_active and code = :code", new MapSqlParameterSource("code", code),
                (rs, n) -> new Reason(rs.getString("code"), rs.getString("label"), rs.getString("direction"),
                        rs.getInt("sort_order"))).stream().findFirst();
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        Integer n = jdbc.queryForObject("select count(*) from branch where tenant_id = :tenantId and id = :branchId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId), Integer.class);
        return n != null && n > 0;
    }

    /** The open financial year of the branch's company that contains {@code day}. */
    public Optional<UUID> openFinancialYear(UUID tenantId, UUID branchId, LocalDate day) {
        return jdbc.query("""
                select fy.id from financial_year fy
                  join branch b on b.tenant_id = fy.tenant_id and b.company_id = fy.company_id
                 where fy.tenant_id = :tenantId and b.id = :branchId and fy.status = 'OPEN'
                   and :day between fy.start_date and fy.end_date""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId).addValue("day", day),
                (rs, n) -> rs.getObject("id", UUID.class)).stream().findFirst();
    }

    /** The batches among {@code ids} that belong to the tenant, with their live balance (no row = nothing on hand). */
    public List<BatchInfo> batchInfo(UUID tenantId, Collection<UUID> ids) {
        return jdbc.query("""
                select b.id, b.branch_id, b.item_id, m.code, m.name, b.batch_no, b.status, b.expiry_date,
                       coalesce(s.qty, 0) as qty
                  from batch b
                  join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
                  left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
                 where b.tenant_id = :tenantId and b.id in (:ids)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids),
                (rs, n) -> new BatchInfo(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getObject("item_id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getString("batch_no"), rs.getString("status"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getBigDecimal("qty")));
    }

    // ------------------------------------------------------------------ read

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        // "for update of a": the lock goes on the adjustment only, not on the branch / reason rows joined for names.
        return jdbc.query(HEADER_SELECT + " and a.id = :id" + (forUpdate ? " for update of a" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), HEADER).stream().findFirst();
    }

    /** Same person, same key: the document that key already made, if any. */
    public Optional<Header> findByKey(UUID tenantId, UUID userId, String key) {
        return jdbc.query(HEADER_SELECT + " and a.created_by = :userId and a.idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId).addValue("key", key),
                HEADER).stream().findFirst();
    }

    /** Serialises two requests carrying one key until the first commits, so the second sees its document. */
    public void lockKey(UUID tenantId, UUID userId, String key) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(:k, 0))::text",
                new MapSqlParameterSource("k", tenantId + ":" + userId + ":" + key), String.class);
    }

    public List<Line> lines(UUID tenantId, UUID adjustmentId) {
        return jdbc.query("""
                select l.id, l.line_no, l.batch_id, l.item_id, l.item_code, l.item_name, l.batch_no, b.expiry_date,
                       b.mrp, l.qty_change, l.qty_before, l.qty_after
                  from stock_adjustment_line l
                  join batch b on b.tenant_id = l.tenant_id and b.id = l.batch_id
                 where l.tenant_id = :tenantId and l.adjustment_id = :id order by l.line_no""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", adjustmentId),
                (rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"),
                        rs.getObject("batch_id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getString("batch_no"),
                        rs.getObject("expiry_date", LocalDate.class), rs.getBigDecimal("mrp"),
                        rs.getBigDecimal("qty_change"), rs.getBigDecimal("qty_before"),
                        rs.getBigDecimal("qty_after")));
    }

    /** Newest first; {@code from} / {@code to} are the first instant of the first day and of the day after the last. */
    public Page page(UUID tenantId, String status, UUID branchId, String q, Instant from, Instant toExclusive,
            int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("offset", offset)
                .addValue("limit", limit);
        StringBuilder where = new StringBuilder();
        if (status != null) {
            where.append(" and a.status = :status");
            p.addValue("status", status);
        }
        if (branchId != null) {
            where.append(" and a.branch_id = :branchId");
            p.addValue("branchId", branchId);
        }
        if (q != null) {
            where.append(" and (lower(a.doc_no) like :q escape '\\' or lower(a.note) like :q escape '\\')");
            p.addValue("q", "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        if (from != null) {
            where.append(" and a.created_at >= :from");
            p.addValue("from", Timestamp.from(from));
        }
        if (toExclusive != null) {
            where.append(" and a.created_at < :to");
            p.addValue("to", Timestamp.from(toExclusive));
        }
        Long total = jdbc.queryForObject("select count(*) from stock_adjustment a where a.tenant_id = :tenantId" + where,
                p, Long.class);
        return new Page(jdbc.query(HEADER_SELECT + where + " order by a.created_at desc, a.id desc "
                + "offset :offset limit :limit", p, HEADER), total == null ? 0 : total);
    }

    // ------------------------------------------------------------------ write

    public UUID insertHeader(UUID tenantId, UUID branchId, UUID fyId, String docNo, String reasonCode, String note,
            String idempotencyKey, String requestHash, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into stock_adjustment (id, tenant_id, branch_id, fy_id, doc_no, reason_code, note,
                       idempotency_key, request_hash, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :reason, :note, :key, :hash, :now, :userId, :now,
                        :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("fyId", fyId).addValue("docNo", docNo).addValue("reason", reasonCode)
                        .addValue("note", note).addValue("key", idempotencyKey).addValue("hash", requestHash)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public void insertLine(UUID tenantId, UUID branchId, UUID adjustmentId, int lineNo, NewLine l, UUID userId,
            Instant now) {
        jdbc.update("""
                insert into stock_adjustment_line (id, tenant_id, branch_id, adjustment_id, line_no, batch_id, item_id,
                       item_code, item_name, batch_no, qty_change, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :adjustmentId, :lineNo, :batchId, :itemId, :itemCode, :itemName,
                        :batchNo, :qty, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId)
                        .addValue("branchId", branchId).addValue("adjustmentId", adjustmentId)
                        .addValue("lineNo", lineNo).addValue("batchId", l.batchId()).addValue("itemId", l.itemId())
                        .addValue("itemCode", l.itemCode()).addValue("itemName", l.itemName())
                        .addValue("batchNo", l.batchNo()).addValue("qty", l.qtyChange())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Pending to APPROVED / REJECTED / CANCELLED; the service has checked who may and that it is still pending. */
    public void decide(UUID tenantId, UUID id, String status, UUID userId, String decisionNote, Instant now) {
        jdbc.update("""
                update stock_adjustment set status = :status, decided_by = :userId, decided_at = :now,
                       decision_note = :note, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("status", status)
                        .addValue("userId", userId).addValue("note", decisionNote)
                        .addValue("now", Timestamp.from(now)));
    }

    /** Records the balance before and after on a line as it is applied. */
    public void applyLine(UUID tenantId, UUID lineId, BigDecimal before, BigDecimal after, UUID userId, Instant now) {
        jdbc.update("""
                update stock_adjustment_line set qty_before = :before, qty_after = :after, updated_at = :now,
                       updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", lineId).addValue("before", before)
                        .addValue("after", after).addValue("userId", userId).addValue("now", Timestamp.from(now)));
    }

    // ------------------------------------------------------------------ stock ledger (same transaction as approve)

    /** Gives every batch a balance row (0 on hand) so it can be locked; batches that have one are left alone. */
    public void ensureBalances(UUID tenantId, Collection<UUID> batchIds, UUID userId, Instant now) {
        jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, created_by, updated_at,
                                           updated_by)
                select b.id, b.tenant_id, b.branch_id, 0, :now, :userId, :now, :userId
                  from batch b where b.tenant_id = :tenantId and b.id in (:ids)
                on conflict (batch_id) do nothing""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", batchIds)
                        .addValue("userId", userId).addValue("now", Timestamp.from(now)));
    }

    /**
     * Locks one batch's balance row FOR UPDATE and reads it with the batch's status and expiry. The caller calls this
     * in ascending batch id order for all the lines, so two approvals can never wait on each other (no deadlock).
     */
    public LockedBatch lockBalance(UUID tenantId, UUID batchId) {
        return jdbc.queryForObject("""
                select b.id, b.batch_no, b.status, b.expiry_date, s.qty
                  from stock_balance s
                  join batch b on b.tenant_id = s.tenant_id and b.id = s.batch_id
                 where s.tenant_id = :tenantId and s.batch_id = :batchId
                   for update of s""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("batchId", batchId),
                (rs, n) -> new LockedBatch(rs.getObject("id", UUID.class), rs.getString("batch_no"),
                        rs.getString("status"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getBigDecimal("qty")));
    }

    public void insertMovement(UUID tenantId, UUID branchId, UUID batchId, BigDecimal qtyChange, String movementType,
            String sourceType, UUID sourceId, UUID sourceLineId, UUID userId, Instant now) {
        jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                       source_type, source_id, source_line_id, occurred_at, created_at, created_by)
                values (:id, :tenantId, :branchId, :batchId, :qty, :type, :sourceType, :sourceId, :sourceLineId,
                        :now, :now, :userId)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId)
                        .addValue("branchId", branchId).addValue("batchId", batchId).addValue("qty", qtyChange)
                        .addValue("type", movementType).addValue("sourceType", sourceType)
                        .addValue("sourceId", sourceId).addValue("sourceLineId", sourceLineId)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void setBalance(UUID tenantId, UUID batchId, BigDecimal qty, UUID userId, Instant now) {
        jdbc.update("""
                update stock_balance set qty = :qty, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and batch_id = :batchId""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("batchId", batchId).addValue("qty", qty)
                        .addValue("userId", userId).addValue("now", Timestamp.from(now)));
    }

    private static Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
        return at == null ? null : at.toInstant();
    }
}
