package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** Stock counts (INV-09). Every statement names the tenant; stock changes only as COUNT ledger rows. */
@Repository
public class StockCountQueries {

    public record Header(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, String scope, String status, String notes, Instant postedAt,
            String cancelReason, UUID idempotencyKey, long version, long lines, long counted, long differences) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry, BigDecimal unitCost, BigDecimal systemQty,
            BigDecimal countedQty, BigDecimal varianceQty) {
    }

    /** A batch of the branch with what the system holds now. */
    public record Snapshot(UUID batchId, UUID itemId, String batchNo, LocalDate expiry, BigDecimal unitCost, BigDecimal qty) {
    }

    public record Filter(String status, UUID branchId) {
    }

    private final NativeSql db;

    StockCountQueries(NativeSql db) {
        this.db = db;
    }

    public List<Snapshot> snapshot(UUID tenantId, UUID branchId, Collection<UUID> itemIds, int limit) {
        SqlValues p = SqlValues.of("t", tenantId).and("branch", branchId).and("limit", limit);
        String items = "";
        if (itemIds != null) {
            items = " and b.item_id in (:items)";
            p.and("items", itemIds);
        }
        return db.list("""
                select b.id, b.item_id, b.batch_no, b.expiry_date, b.landed_cost, s.qty
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                  join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.branch_id = :branch and s.qty > 0""" + items + """

                 order by i.name, b.expiry_date, b.batch_no limit :limit""", p,
                row -> new Snapshot(row.uuid(0), row.uuid(1), row.text(2), row.day(3),
                        row.decimal(4) == null ? BigDecimal.ZERO : row.decimal(4), row.decimal(5)));
    }

    private static final String HEADER = """
            select c.id, c.branch_id, b.name as branch_name, c.doc_no, c.doc_date, c.scope, c.status, c.notes, c.posted_at, c.cancel_reason, c.idempotency_key, c.version,
                   (select count(*) from stock_count_line l where l.count_id = c.id) as lines,
                   (select count(*) from stock_count_line l where l.count_id = c.id and l.counted_qty is not null) as counted,
                   (select count(*) from stock_count_line l where l.count_id = c.id and l.counted_qty is not null and l.counted_qty <> l.system_qty) as differences
              from stock_count c join branch b on b.id = c.branch_id where c.tenant_id = :t""";

    public Optional<Header> find(UUID tenantId, UUID id) {
        return db.list(HEADER + " and c.id = :id", SqlValues.of("t", tenantId).and("id", id), StockCountQueries::header).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return db.list(HEADER + " and c.idempotency_key = :key", SqlValues.of("t", tenantId).and("key", key), StockCountQueries::header).stream().findFirst();
    }

    private static String where(Filter f, SqlValues p) {
        StringBuilder w = new StringBuilder();
        if (f.status() != null) {
            w.append(" and c.status = :status");
            p.and("status", f.status());
        }
        if (f.branchId() != null) {
            w.append(" and c.branch_id = :branch");
            p.and("branch", f.branchId());
        }
        return w.toString();
    }

    public long count(UUID tenantId, Filter f) {
        SqlValues p = SqlValues.of("t", tenantId);
        return db.count("select count(*) from stock_count c where c.tenant_id = :t" + where(f, p), p);
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int size) {
        SqlValues p = SqlValues.of("t", tenantId).and("offset", offset).and("size", size);
        return db.list(HEADER + where(f, p) + " order by c.doc_date desc, c.created_at desc, c.id desc offset :offset limit :size", p, StockCountQueries::header);
    }

    public List<Line> lines(UUID tenantId, UUID countId) {
        return db.list("""
                select l.id, l.line_no, l.item_id, i.name as item_name, l.batch_id, l.batch_no, l.expiry_date, l.unit_cost, l.system_qty, l.counted_qty, l.variance_qty
                  from stock_count_line l join item i on i.id = l.item_id where l.tenant_id = :t and l.count_id = :c order by l.line_no""",
                SqlValues.of("t", tenantId).and("c", countId),
                row -> new Line(row.uuid(0), row.number(1), row.uuid(2), row.text(3), row.uuid(4), row.text(5),
                        row.day(6), row.decimal(7), row.decimal(8), row.decimal(9), row.decimal(10)));
    }

    private static Header header(SqlRow row) {
        Instant posted = row.instant("posted_at");
        return new Header(row.uuid("id"), row.uuid("branch_id"), row.text("branch_name"), row.text("doc_no"), row.day("doc_date"),
                row.text("scope"), row.text("status"), row.text("notes"), posted, row.text("cancel_reason"),
                row.uuid("idempotency_key"), row.count("version"), row.count("lines"), row.count("counted"), row.count("differences"));
    }
}
