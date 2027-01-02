package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** The latest batch's MRP and cost of a medicine (PRC-03). Read-only; names the tenant. */
@Repository
public class ItemRateQueries {

    public record Row(BigDecimal mrp, BigDecimal cost) {
    }

    private final NativeSql db;

    ItemRateQueries(NativeSql db) {
        this.db = db;
    }

    public Optional<Row> latest(UUID tenantId, UUID itemId) {
        return db.list("select mrp, coalesce(landed_cost, purchase_rate) as cost from batch where tenant_id = :t and item_id = :i and status <> 'RECALLED' order by created_at desc, id desc limit 1",
                SqlValues.of("t", tenantId).and("i", itemId), row -> new Row(row.decimal("mrp"), row.decimal("cost"))).stream().findFirst();
    }
}
