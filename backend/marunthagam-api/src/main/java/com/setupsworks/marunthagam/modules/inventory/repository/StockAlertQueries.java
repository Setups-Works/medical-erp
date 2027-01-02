package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** What the low-stock and near-expiry alerts watch (NTF-05): read only, always under one tenant. */
@Repository
public class StockAlertQueries {

    private final NativeSql db;

    StockAlertQueries(NativeSql db) {
        this.db = db;
    }

    public record LowItem(UUID itemId, String itemName, UUID branchId, String branchName, BigDecimal onHand,
            BigDecimal minQty) {
    }

    public record ExpiringBatch(UUID batchId, UUID itemId, String itemName, UUID branchId, String branchName,
            String batchNo, LocalDate expiryDate, BigDecimal qty) {
    }

    /** Items whose stock in ACTIVE batches is at or under the reorder level of that branch (a level of 0 means none set). */
    public List<LowItem> lowStock(UUID tenantId) {
        return db.list("""
                select s.item_id, m.name as item_name, s.branch_id, br.name as branch_name, s.min_qty,
                       coalesce(sum(sb.qty), 0) as on_hand
                  from item_branch_setting s
                  join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
                  join branch br on br.tenant_id = s.tenant_id and br.id = s.branch_id
                  left join batch b on b.tenant_id = s.tenant_id and b.branch_id = s.branch_id
                       and b.item_id = s.item_id and b.status = 'ACTIVE'
                  left join stock_balance sb on sb.tenant_id = b.tenant_id and sb.batch_id = b.id
                 where s.tenant_id = :tenantId and s.min_qty > 0 and m.is_active
                 group by s.item_id, m.name, s.branch_id, br.name, s.min_qty
                having coalesce(sum(sb.qty), 0) <= s.min_qty
                 order by br.name, m.name, s.item_id""",
                SqlValues.of("tenantId", tenantId),
                row -> new LowItem(row.uuid("item_id"), row.text("item_name"),
                        row.uuid("branch_id"), row.text("branch_name"),
                        row.decimal("on_hand"), row.decimal("min_qty")));
    }

    /** ACTIVE batches with stock whose expiry falls between {@code today} and {@code until}, soonest first. */
    public List<ExpiringBatch> expiring(UUID tenantId, LocalDate today, LocalDate until) {
        return db.list("""
                select b.id, b.item_id, m.name as item_name, b.branch_id, br.name as branch_name, b.batch_no,
                       b.expiry_date, sb.qty
                  from batch b
                  join stock_balance sb on sb.tenant_id = b.tenant_id and sb.batch_id = b.id
                  join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
                  join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
                 where b.tenant_id = :tenantId and b.status = 'ACTIVE' and sb.qty > 0
                   and b.expiry_date between :today and :until
                 order by b.expiry_date, b.id""",
                SqlValues.of("tenantId", tenantId).and("today", today)
                        .and("until", until),
                row -> new ExpiringBatch(row.uuid("id"), row.uuid("item_id"),
                        row.text("item_name"), row.uuid("branch_id"),
                        row.text("branch_name"), row.text("batch_no"),
                        row.day("expiry_date"), row.decimal("qty")));
    }
}
