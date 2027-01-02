package com.setupsworks.marunthagam.modules.inventory.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.api.ManufacturerStock;

import org.springframework.stereotype.Repository;

/** Stock on hand, expired and near expiry per manufacturer. */
@Repository
public class ManufacturerStockQueries {

    private final NativeSql db;

    ManufacturerStockQueries(NativeSql db) {
        this.db = db;
    }

    public List<ManufacturerStock.Row> rows(UUID tenantId, UUID branchId, LocalDate today, LocalDate near) {
        return db.list("""
                select coalesce(cast(g.id as text), '') as k, coalesce(min(g.name), '') as name,
                       coalesce(sum(s.qty), 0) as qty,
                       coalesce(sum(s.qty * coalesce(b.landed_cost, b.purchase_rate, 0)), 0) as value,
                       coalesce(sum(s.qty) filter (where b.expiry_date < :today), 0) as expired_qty,
                       coalesce(sum(s.qty * coalesce(b.landed_cost, b.purchase_rate, 0)) filter (where b.expiry_date < :today), 0) as expired_value,
                       coalesce(sum(s.qty) filter (where b.expiry_date >= :today and b.expiry_date <= :near), 0) as near_qty,
                       coalesce(sum(s.qty * coalesce(b.landed_cost, b.purchase_rate, 0)) filter (where b.expiry_date >= :today and b.expiry_date <= :near), 0) as near_value,
                       count(*) as batches
                  from stock_balance s
                  join batch b on b.id = s.batch_id and b.tenant_id = s.tenant_id
                  join item m on m.id = b.item_id and m.tenant_id = b.tenant_id
                  left join manufacturer g on g.id = m.manufacturer_id and g.tenant_id = m.tenant_id
                 where s.tenant_id = :t and s.qty > 0 and (cast(:branchId as uuid) is null or s.branch_id = :branchId)
                 group by 1
                 order by 4 desc, 2, 1""",
                SqlValues.of("t", tenantId).and("branchId", branchId).and("today", today).and("near", near),
                row -> new ManufacturerStock.Row(row.text("k"), row.text("name"), row.decimal("qty"), row.decimal("value"),
                        row.decimal("expired_qty"), row.decimal("expired_value"), row.decimal("near_qty"), row.decimal("near_value"),
                        row.count("batches")));
    }
}
