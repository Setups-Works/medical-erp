package com.setupsworks.marunthagam.modules.inventory.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.function.Function;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;

import org.springframework.stereotype.Repository;

/** The batches a sale may take from, and the facts the last check before a sale needs. */
@Repository
public class SaleStockQueries {

    public record Facts(UUID id, UUID itemId, String batchNo, LocalDate expiry, String status) {
    }

    private static final Function<SqlRow, SaleStock.Batch> BATCH = row -> new SaleStock.Batch(row.uuid("id"), row.uuid("item_id"),
            row.text("batch_no"), row.day("expiry_date"), row.decimal("mrp"), row.decimal("selling_rate"), row.decimal("qty"),
            row.decimal("unit_cost"));

    private final NativeSql db;

    SaleStockQueries(NativeSql db) {
        this.db = db;
    }

    public List<SaleStock.Batch> sellable(UUID tenantId, UUID branchId, Collection<UUID> itemIds, LocalDate lastBlockedDate) {
        return db.list("""
                select b.id, b.item_id, b.batch_no, b.expiry_date, b.mrp, b.selling_rate, s.qty,
                       coalesce(b.landed_cost, b.purchase_rate) as unit_cost
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :tenantId and b.branch_id = :branchId and b.item_id in (:items)
                   and b.status = 'ACTIVE' and s.qty > 0 and b.expiry_date > :blocked
                 order by b.expiry_date, b.batch_no, b.id""",
                SqlValues.of("tenantId", tenantId).and("branchId", branchId).and("items", itemIds).and("blocked", lastBlockedDate), BATCH);
    }

    public List<SaleStock.Batch> allSellable(UUID tenantId, UUID branchId, LocalDate lastBlockedDate, int limit) {
        return db.list("""
                select b.id, b.item_id, b.batch_no, b.expiry_date, b.mrp, b.selling_rate, s.qty,
                       coalesce(b.landed_cost, b.purchase_rate) as unit_cost
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :tenantId and b.branch_id = :branchId
                   and b.status = 'ACTIVE' and s.qty > 0 and b.expiry_date > :blocked
                 order by b.item_id, b.expiry_date, b.batch_no, b.id
                 limit :limit""",
                SqlValues.of("tenantId", tenantId).and("branchId", branchId).and("blocked", lastBlockedDate).and("limit", limit), BATCH);
    }

    /** With a share lock: a block recorded at the same moment either waits for this sale or is seen by it. */
    public List<Facts> lockFacts(UUID tenantId, UUID branchId, Collection<UUID> batchIds) {
        return db.list("""
                select id, item_id, batch_no, expiry_date, status from batch
                 where tenant_id = :tenantId and branch_id = :branchId and id in (:ids)
                 order by id for share""", SqlValues.of("tenantId", tenantId).and("branchId", branchId).and("ids", batchIds),
                row -> new Facts(row.uuid("id"), row.uuid("item_id"), row.text("batch_no"), row.day("expiry_date"), row.text("status")));
    }
}
