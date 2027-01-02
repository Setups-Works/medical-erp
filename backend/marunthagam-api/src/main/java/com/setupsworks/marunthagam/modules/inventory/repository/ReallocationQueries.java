package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** What reallocation reads: stock per branch and medicine, and the sales in the ledger. Read-only; every statement names the tenant. */
@Repository
public class ReallocationQueries {

    /** Unexpired, active stock of one medicine at one branch; {@code shortQty} is what expires within the window. */
    public record Stock(UUID branchId, UUID itemId, String itemName, BigDecimal onHand, BigDecimal shortQty, LocalDate earliestExpiry) {
    }

    /** Sales (SALE rows less sales returns) of one medicine at one branch: units in the demand window and the last sale in the non-moving window. */
    public record Sales(UUID branchId, UUID itemId, BigDecimal soldInWindow, Instant lastSale) {
    }

    private final NativeSql db;

    ReallocationQueries(NativeSql db) {
        this.db = db;
    }

    public List<Stock> stock(UUID tenantId, LocalDate today, LocalDate shortUntil) {
        return db.list("""
                select b.branch_id, b.item_id, i.name, sum(s.qty) as on_hand, coalesce(sum(s.qty) filter (where b.expiry_date <= :until), 0) as short_qty,
                       min(b.expiry_date) as earliest
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                  join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.status = 'ACTIVE' and b.expiry_date >= :today and s.qty > 0
                 group by b.branch_id, b.item_id, i.name""",
                SqlValues.of("t", tenantId).and("today", today).and("until", shortUntil),
                row -> new Stock(row.uuid("branch_id"), row.uuid("item_id"), row.text("name"), row.decimal("on_hand"),
                        row.decimal("short_qty"), row.day("earliest")));
    }

    public List<Sales> sales(UUID tenantId, Instant demandFrom, Instant nonMovingFrom) {
        return db.list("""
                select m.branch_id, b.item_id,
                       coalesce(-sum(m.qty_change) filter (where m.occurred_at >= :demandFrom and m.movement_type in ('SALE', 'SALES_RETURN')), 0) as sold,
                       max(m.occurred_at) filter (where m.movement_type = 'SALE') as last_sale
                  from inventory_movement m join batch b on b.id = m.batch_id and b.tenant_id = m.tenant_id
                 where m.tenant_id = :t and m.movement_type in ('SALE', 'SALES_RETURN') and m.occurred_at >= :from
                 group by m.branch_id, b.item_id""",
                SqlValues.of("t", tenantId).and("demandFrom", demandFrom).and("from", nonMovingFrom.isBefore(demandFrom) ? nonMovingFrom : demandFrom),
                row -> {
                    Instant last = row.instant("last_sale");
                    return new Sales(row.uuid("branch_id"), row.uuid("item_id"), row.decimal("sold"), last);
                });
    }
}
