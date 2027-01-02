package com.setupsworks.marunthagam.modules.inventory.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.api.BranchStock;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;

import org.springframework.stereotype.Repository;

/** What stock is worth per branch, and what the goods of sales invoices cost. The cost rule is that of {@link StockRules}. */
@Repository
public class BranchStockQueries {

    private static final String VALUE = "round(s.qty * coalesce(b.landed_cost, b.purchase_rate, 0), 4)";
    private static final String EXPIRED = "b.expiry_date < :today";
    private static final String NEAR = "b.expiry_date >= :today and b.expiry_date <= :nearLimit";

    private final NativeSql db;

    BranchStockQueries(NativeSql db) {
        this.db = db;
    }

    public Map<UUID, BranchStock.Figures> byBranch(UUID tenantId, LocalDate today, LocalDate nearLimit) {
        Map<UUID, BranchStock.Figures> out = new HashMap<>();
        db.list("select s.branch_id, coalesce(sum(" + VALUE + "), 0) as stock_value, "
                + "count(*) filter (where " + EXPIRED + ") as expired, "
                + "coalesce(sum(" + VALUE + ") filter (where " + EXPIRED + "), 0) as expired_value, "
                + "count(*) filter (where " + NEAR + ") as near, "
                + "coalesce(sum(" + VALUE + ") filter (where " + NEAR + "), 0) as near_value "
                + "from stock_balance s join batch b on b.tenant_id = s.tenant_id and b.id = s.batch_id "
                + "where s.tenant_id = :tenantId and s.qty > 0 group by s.branch_id",
                SqlValues.of("tenantId", tenantId).and("today", today).and("nearLimit", nearLimit),
                row -> out.put(row.uuid("branch_id"), new BranchStock.Figures(row.decimal("stock_value"), row.count("expired"),
                        row.decimal("expired_value"), row.count("near"), row.decimal("near_value"))));
        return out;
    }

    public Map<UUID, BranchStock.SaleCost> saleCosts(UUID tenantId, Collection<UUID> invoiceIds) {
        Map<UUID, BranchStock.SaleCost> out = new HashMap<>();
        db.list("""
                select invoice_id, coalesce(sum(cost), 0) as cost, count(*) filter (where costed) as costed_lines
                  from (select m.source_id as invoice_id, m.source_line_id,
                               round(sum(-m.qty_change * coalesce(b.landed_cost, b.purchase_rate, 0)), 4) as cost,
                               bool_and(coalesce(b.landed_cost, b.purchase_rate) is not null) as costed
                          from inventory_movement m
                          join batch b on b.tenant_id = m.tenant_id and b.id = m.batch_id
                         where m.tenant_id = :tenantId and m.movement_type = 'SALE' and m.source_type = 'SALES_INVOICE'
                           and m.source_id in (:ids)
                         group by m.source_id, m.source_line_id) per_line
                 group by invoice_id""", SqlValues.of("tenantId", tenantId).and("ids", invoiceIds),
                row -> out.put(row.uuid("invoice_id"), new BranchStock.SaleCost(row.decimal("cost"), (int) row.count("costed_lines"))));
        return out;
    }
}
