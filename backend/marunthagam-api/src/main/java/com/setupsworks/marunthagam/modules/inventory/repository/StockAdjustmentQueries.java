package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.function.Function;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** What the stock adjustment screens read (INV-07), with the names of the branch, reason, medicine and batch. */
@Repository
public class StockAdjustmentQueries {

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

    private static final Function<SqlRow, Header> HEADER = row -> new Header(row.uuid("id"),
            row.uuid("branch_id"), row.text("branch_name"), row.uuid("fy_id"),
            row.text("doc_no"), row.text("status"), row.text("reason_code"),
            row.text("reason_label"), row.text("note"), row.uuid("created_by"),
            row.instant("created_at"), row.uuid("decided_by"), row.instant("decided_at"),
            row.text("decision_note"), row.text("request_hash"), row.count("line_count"),
            row.instant("updated_at"), row.count("version"));

    private final NativeSql db;

    StockAdjustmentQueries(NativeSql db) {
        this.db = db;
    }

    // ------------------------------------------------------------------ reasons, lookups

    /** Active reasons in their display order; the list is the same for every tenant. */
    public List<Reason> activeReasons() {
        return db.list("select code, label, direction, sort_order from stock_adjustment_reason "
                + "where is_active order by sort_order, code", SqlValues.none(),
                row -> new Reason(row.text("code"), row.text("label"), row.text("direction"),
                        row.number("sort_order")));
    }

    public Optional<Reason> activeReason(String code) {
        return db.list("select code, label, direction, sort_order from stock_adjustment_reason "
                + "where is_active and code = :code", SqlValues.of("code", code),
                row -> new Reason(row.text("code"), row.text("label"), row.text("direction"),
                        row.number("sort_order"))).stream().findFirst();
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return db.count("select count(*) from branch where tenant_id = :tenantId and id = :branchId",
                SqlValues.of("tenantId", tenantId).and("branchId", branchId)) > 0;
    }

    /** The open financial year of the branch's company that contains {@code day}. */
    public Optional<UUID> openFinancialYear(UUID tenantId, UUID branchId, LocalDate day) {
        return db.list("""
                select fy.id from financial_year fy
                  join branch b on b.tenant_id = fy.tenant_id and b.company_id = fy.company_id
                 where fy.tenant_id = :tenantId and b.id = :branchId and fy.status = 'OPEN'
                   and :day between fy.start_date and fy.end_date""",
                SqlValues.of("tenantId", tenantId).and("branchId", branchId).and("day", day),
                row -> row.uuid("id")).stream().findFirst();
    }

    /** The batches among {@code ids} that belong to the tenant, with their live balance (no row = nothing on hand). */
    public List<BatchInfo> batchInfo(UUID tenantId, Collection<UUID> ids) {
        return db.list("""
                select b.id, b.branch_id, b.item_id, m.code, m.name, b.batch_no, b.status, b.expiry_date,
                       coalesce(s.qty, 0) as qty
                  from batch b
                  join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
                  left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
                 where b.tenant_id = :tenantId and b.id in (:ids)""",
                SqlValues.of("tenantId", tenantId).and("ids", ids),
                row -> new BatchInfo(row.uuid("id"), row.uuid("branch_id"),
                        row.uuid("item_id"), row.text("code"), row.text("name"),
                        row.text("batch_no"), row.text("status"), row.day("expiry_date"),
                        row.decimal("qty")));
    }

    // ------------------------------------------------------------------ read

    public Optional<Header> find(UUID tenantId, UUID id) {
        return db.list(HEADER_SELECT + " and a.id = :id",
                SqlValues.of("tenantId", tenantId).and("id", id), HEADER).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID adjustmentId) {
        return db.list("""
                select l.id, l.line_no, l.batch_id, l.item_id, l.item_code, l.item_name, l.batch_no, b.expiry_date,
                       b.mrp, l.qty_change, l.qty_before, l.qty_after
                  from stock_adjustment_line l
                  join batch b on b.tenant_id = l.tenant_id and b.id = l.batch_id
                 where l.tenant_id = :tenantId and l.adjustment_id = :id order by l.line_no""",
                SqlValues.of("tenantId", tenantId).and("id", adjustmentId),
                row -> new Line(row.uuid("id"), row.number("line_no"),
                        row.uuid("batch_id"), row.uuid("item_id"),
                        row.text("item_code"), row.text("item_name"), row.text("batch_no"),
                        row.day("expiry_date"), row.decimal("mrp"),
                        row.decimal("qty_change"), row.decimal("qty_before"),
                        row.decimal("qty_after")));
    }

    /** Newest first; {@code from} / {@code to} are the first instant of the first day and of the day after the last. */
    public Page page(UUID tenantId, String status, UUID branchId, String q, Instant from, Instant toExclusive,
            int offset, int limit) {
        SqlValues p = SqlValues.of("tenantId", tenantId).and("offset", offset)
                .and("limit", limit);
        StringBuilder where = new StringBuilder();
        if (status != null) {
            where.append(" and a.status = :status");
            p.and("status", status);
        }
        if (branchId != null) {
            where.append(" and a.branch_id = :branchId");
            p.and("branchId", branchId);
        }
        if (q != null) {
            where.append(" and (lower(a.doc_no) like :q escape '!' or lower(a.note) like :q escape '!')");
            p.and("q", SearchText.contains(q));
        }
        if (from != null) {
            where.append(" and a.created_at >= :from");
            p.and("from", from);
        }
        if (toExclusive != null) {
            where.append(" and a.created_at < :to");
            p.and("to", toExclusive);
        }
        long total = db.count("select count(*) from stock_adjustment a where a.tenant_id = :tenantId" + where,
                p);
        return new Page(db.list(HEADER_SELECT + where + " order by a.created_at desc, a.id desc "
                + "offset :offset limit :limit", p, HEADER), total);
    }
}
