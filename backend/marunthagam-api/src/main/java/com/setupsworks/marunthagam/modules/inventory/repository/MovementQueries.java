package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.dto.request.MovementDirection;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementRules;

import org.springframework.stereotype.Repository;

/**
 * Read side of the movement history (INV-02 / RPT-04): every movement of the tenant in a period, newest first. Plain
 * JDBC, every value a bound parameter, only fixed clause text is joined. Runs under the caller's RLS tenant and also
 * filters on {@code tenant_id} so the tenant-leading index is used. The period arrives as two instants (start of the
 * first day, start of the day after the last), so no calendar logic is written here.
 */
@Repository
public class MovementQueries {

    /** What narrows the list; every field except the tenant and the period may be null (= no filter). */
    public record Filter(UUID tenantId, Instant start, Instant endExclusive, String type, MovementDirection direction,
            UUID itemId, UUID branchId, String search) {
    }

    public record Row(UUID id, Instant occurredAt, String movementType, BigDecimal qtyChange, UUID batchId,
            String batchNo, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            String sourceType, UUID sourceId, String sourceNo) {
    }

    /** Over the whole filtered set: quantities in and out (out as a positive number) and the number of movements. */
    public record Summary(BigDecimal inQty, BigDecimal outQty, long count) {
    }

    private static final String FROM = """
              from inventory_movement mv
              join batch b on b.tenant_id = mv.tenant_id and b.id = mv.batch_id
              join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
              join branch br on br.tenant_id = mv.tenant_id and br.id = mv.branch_id
              left join stock_adjustment sa on mv.source_type = :adjustmentSource and sa.tenant_id = mv.tenant_id
                                           and sa.id = mv.source_id
             where mv.tenant_id = :tenantId and mv.occurred_at >= :start and mv.occurred_at < :end""";

    private final NativeSql db;

    MovementQueries(NativeSql db) {
        this.db = db;
    }

    public Summary summary(Filter f) {
        return db.one("""
                select count(*) as n,
                       coalesce(sum(mv.qty_change) filter (where mv.qty_change > 0), 0) as qty_in,
                       coalesce(-sum(mv.qty_change) filter (where mv.qty_change < 0), 0) as qty_out """
                + FROM + where(f), params(f),
                row -> new Summary(row.decimal("qty_in"), row.decimal("qty_out"), row.count("n")));
    }

    /** Latest first; ties by id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Row> page(Filter f, int offset, int limit) {
        SqlValues p = params(f).and("offset", offset).and("limit", limit);
        return db.list("""
                select mv.id, mv.occurred_at, mv.movement_type, mv.qty_change, mv.batch_id, b.batch_no,
                       b.item_id, m.code as item_code, m.name as item_name, mv.branch_id, br.name as branch_name,
                       mv.source_type, mv.source_id, sa.doc_no as source_no """
                + FROM + where(f) + " order by mv.occurred_at desc, mv.id desc offset :offset limit :limit", p,
                row -> new Row(row.uuid("id"),
                        row.instant("occurred_at"), row.text("movement_type"),
                        row.decimal("qty_change"), row.uuid("batch_id"), row.text("batch_no"),
                        row.uuid("item_id"), row.text("item_code"), row.text("item_name"),
                        row.uuid("branch_id"), row.text("branch_name"),
                        row.text("source_type"), row.uuid("source_id"),
                        row.text("source_no")));
    }

    private static String where(Filter f) {
        StringBuilder sql = new StringBuilder();
        if (f.type() != null) {
            sql.append(" and mv.movement_type = :type");
        }
        if (f.direction() == MovementDirection.IN) {
            sql.append(" and mv.qty_change > 0");
        } else if (f.direction() == MovementDirection.OUT) {
            sql.append(" and mv.qty_change < 0");
        }
        if (f.itemId() != null) {
            sql.append(" and b.item_id = :itemId");
        }
        if (f.branchId() != null) {
            sql.append(" and mv.branch_id = :branchId");
        }
        if (f.search() != null) {
            sql.append(" and (lower(m.name) like :pattern escape '!' or lower(m.code) like :pattern escape '!'"
                    + " or lower(b.batch_no) like :pattern escape '!')");
        }
        return sql.toString();
    }

    private static SqlValues params(Filter f) {
        SqlValues p = SqlValues.of("tenantId", f.tenantId()).and("start",
                f.start())
                .and("end", f.endExclusive())
                .and("adjustmentSource", MovementRules.SOURCE_STOCK_ADJUSTMENT);
        if (f.type() != null) {
            p.and("type", f.type());
        }
        if (f.itemId() != null) {
            p.and("itemId", f.itemId());
        }
        if (f.branchId() != null) {
            p.and("branchId", f.branchId());
        }
        if (f.search() != null) {
            p.and("pattern", SearchText.contains(f.search()));
        }
        return p;
    }
}
