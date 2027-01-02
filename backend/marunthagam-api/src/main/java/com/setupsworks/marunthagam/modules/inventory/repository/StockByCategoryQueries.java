package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/**
 * Stock on hand grouped by batch category (IJX-03). One row per category that is active or holds stock, plus one for stock
 * with no category. Only batches with stock count. Value is quantity x cost per unit (landed cost, else purchase rate),
 * rounded per batch to 4 dp, the same rule as the stock overview; a batch with no known cost adds to
 * {@code missingCostBatches} and nothing to the value.
 */
@Repository
public class StockByCategoryQueries {

    public record Row(UUID categoryId, String code, String name, boolean active, long batchCount, BigDecimal qty,
            BigDecimal value, long missingCostBatches) {
    }

    private static final String HELD = """
            with held as (
                select b.batch_category_id as cid, s.qty, b.landed_cost, b.purchase_rate
                  from batch b
                  join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
                 where b.tenant_id = :tenantId and s.qty > 0 and (cast(:branchId as uuid) is null or b.branch_id = :branchId))
            """;

    private final NativeSql db;

    StockByCategoryQueries(NativeSql db) {
        this.db = db;
    }

    /** Categories by name, then the "no category" row last. */
    public List<Row> byCategory(UUID tenantId, UUID branchId) {
        SqlValues p = SqlValues.of("tenantId", tenantId).and("branchId", branchId);
        List<Row> rows = db.list(HELD + """
                select c.id, c.code, c.name, c.is_active, count(h.cid) as batches, coalesce(sum(h.qty), 0) as qty,
                       coalesce(sum(round(h.qty * coalesce(h.landed_cost, h.purchase_rate), 4)), 0) as value,
                       count(h.cid) filter (where h.landed_cost is null and h.purchase_rate is null) as missing
                  from batch_category c
                  left join held h on h.cid = c.id
                 where c.tenant_id = :tenantId
                 group by c.id, c.code, c.name, c.is_active
                having c.is_active or count(h.cid) > 0
                 order by lower(c.name), c.id""", p, row -> new Row(row.uuid("id"),
                row.text("code"), row.text("name"), row.flag("is_active"), row.count("batches"),
                row.decimal("qty"), row.decimal("value"), row.count("missing")));
        Row none = db.one(HELD + """
                select count(*) as batches, coalesce(sum(qty), 0) as qty,
                       coalesce(sum(round(qty * coalesce(landed_cost, purchase_rate), 4)), 0) as value,
                       count(*) filter (where landed_cost is null and purchase_rate is null) as missing
                  from held where cid is null""", p, row -> new Row(null, null, null, true, row.count("batches"),
                row.decimal("qty"), row.decimal("value"), row.count("missing")));
        java.util.ArrayList<Row> all = new java.util.ArrayList<>(rows);
        all.add(none);
        return all;
    }
}
