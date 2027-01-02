package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** Stock aging (INV-16): stock on hand per medicine and age bucket. Read-only; every statement names the tenant. */
@Repository
public class AgingQueries {

    public record ItemTotal(UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal value) {
    }

    public record Cell(UUID itemId, int bucket, BigDecimal qty, BigDecimal value, long batches) {
    }

    public record BucketTotal(int bucket, BigDecimal qty, BigDecimal value, long batches) {
    }

    private final NativeSql db;

    AgingQueries(NativeSql db) {
        this.db = db;
    }

    /**
     * {@code bucketSql} is a CASE expression the service builds from configured integer edges only (never from a request), over
     * {@code b} (the batch) and {@code :today}; it yields the bucket index of one batch.
     */
    private static String base(String bucketSql, boolean search) {
        return "with held as (select b.item_id, s.qty, s.qty * coalesce(b.landed_cost, 0) as value, " + bucketSql + " as bucket "
                + "from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id "
                + "join item i on i.id = b.item_id and i.tenant_id = b.tenant_id "
                + "where b.tenant_id = :t and s.qty > 0 and b.status <> 'RECALLED' and b.branch_id in (:branches)"
                + (search ? " and (lower(i.name) like :like escape '!' or lower(coalesce(i.code, '')) like :like escape '!')" : "") + ") ";
    }

    private static SqlValues params(UUID tenantId, LocalDate today, Collection<UUID> branches, String like) {
        SqlValues p = SqlValues.of("t", tenantId).and("today", today).and("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches);
        if (like != null) {
            p.and("like", like);
        }
        return p;
    }

    public long countItems(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, String bucketSql) {
        return db.count(base(bucketSql, like != null) + "select count(distinct item_id) from held", params(tenantId, today, branches, like));
    }

    /** Medicines with stock, largest value first. */
    public List<ItemTotal> items(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, String bucketSql, int offset, int limit) {
        SqlValues p = params(tenantId, today, branches, like).and("offset", offset).and("limit", limit);
        return db.list(base(bucketSql, like != null) + "select h.item_id, i.code, i.name, sum(h.qty) as qty, sum(h.value) as value from held h join item i on i.id = h.item_id and i.tenant_id = :t "
                + "group by h.item_id, i.code, i.name order by sum(h.value) desc, i.name, h.item_id offset :offset limit :limit", p,
                row -> new ItemTotal(row.uuid(0), row.text(1), row.text(2), row.decimal(3), row.decimal(4)));
    }

    /** The cells of the given medicines (one per bucket that holds stock). */
    public List<Cell> cells(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, String bucketSql, Collection<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        SqlValues p = params(tenantId, today, branches, like).and("ids", itemIds);
        return db.list(base(bucketSql, like != null) + "select item_id, bucket, sum(qty) as qty, sum(value) as value, count(*) as batches from held where item_id in (:ids) group by item_id, bucket", p,
                row -> new Cell(row.uuid(0), row.number(1), row.decimal(2), row.decimal(3), row.count(4)));
    }

    public List<BucketTotal> buckets(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, String bucketSql) {
        return db.list(base(bucketSql, like != null) + "select bucket, sum(qty) as qty, sum(value) as value, count(*) as batches from held group by bucket", params(tenantId, today, branches, like),
                row -> new BucketTotal(row.number(0), row.decimal(1), row.decimal(2), row.count(3)));
    }
}
