package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** The stock figures the data health page checks (ADM-14). Read only. */
@Repository
public class StockHealthQueries {

    /** {@code total}: how many there are in all, the same on every row. */
    public record Drift(String itemName, String batchNo, BigDecimal balance, BigDecimal ledger, long total) {
    }

    public record Negative(String itemName, String batchNo, BigDecimal qty, long total) {
    }

    private final NativeSql db;

    StockHealthQueries(NativeSql db) {
        this.db = db;
    }

    public List<Drift> drifts(UUID tenantId, int limit) {
        return db.list("""
                select i.name, b.batch_no, coalesce(s.qty, 0) as balance, coalesce(m.qty, 0) as ledger,
                       count(*) over () as total
                  from batch b
                  join item i on i.tenant_id = b.tenant_id and i.id = b.item_id
                  left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
                  left join (select batch_id, sum(qty_change) as qty from inventory_movement
                              where tenant_id = :tenantId group by batch_id) m on m.batch_id = b.id
                 where b.tenant_id = :tenantId and coalesce(s.qty, 0) <> coalesce(m.qty, 0)
                 order by i.name, b.batch_no
                 limit :limit""", SqlValues.of("tenantId", tenantId).and("limit", limit),
                row -> new Drift(row.text("name"), row.text("batch_no"), row.decimal("balance"), row.decimal("ledger"), row.count("total")));
    }

    public List<Negative> negatives(UUID tenantId, int limit) {
        return db.list("""
                select i.name, b.batch_no, m.qty, count(*) over () as total
                  from (select batch_id, sum(qty_change) as qty from inventory_movement
                         where tenant_id = :tenantId group by batch_id having sum(qty_change) < 0) m
                  join batch b on b.tenant_id = :tenantId and b.id = m.batch_id
                  join item i on i.tenant_id = b.tenant_id and i.id = b.item_id
                 order by i.name, b.batch_no
                 limit :limit""", SqlValues.of("tenantId", tenantId).and("limit", limit),
                row -> new Negative(row.text("name"), row.text("batch_no"), row.decimal("qty"), row.count("total")));
    }
}
