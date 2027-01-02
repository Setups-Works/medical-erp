package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/**
 * One batch, the same batch in other branches and its ledger rows. "The same batch" is the medicine, batch number and
 * expiry date. Changes go through the {@link StockBatchRepository}.
 */
@Repository
public class BatchDetailQueries {

    public record Batch(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            String batchNo, LocalDate mfgDate, LocalDate expiryDate, BigDecimal mrp, BigDecimal ptr,
            BigDecimal purchaseRate, BigDecimal landedCost, BigDecimal qty, String status, String blockReason,
            long version, UUID categoryId, String categoryCode, String categoryName) {
    }

    public record Movement(UUID id, Instant occurredAt, String movementType, BigDecimal qtyChange, String sourceType,
            String sourceNo) {
    }

    private static final String SELECT = """
            select b.id, b.item_id, i.code as item_code, i.name as item_name, b.branch_id, br.name as branch_name,
                   b.batch_no, b.mfg_date, b.expiry_date, b.mrp, b.ptr, b.purchase_rate, b.landed_cost,
                   coalesce(s.qty, 0) as qty, b.status, b.block_reason, b.version,
                   b.batch_category_id, c.code as category_code, c.name as category_name
              from batch b
              left join batch_category c on c.tenant_id = b.tenant_id and c.id = b.batch_category_id
              join item i on i.tenant_id = b.tenant_id and i.id = b.item_id
              join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
              left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
             where b.tenant_id = :tenantId""";

    private final NativeSql db;

    BatchDetailQueries(NativeSql db) {
        this.db = db;
    }

    public Optional<Batch> find(UUID tenantId, UUID id) {
        return query(SELECT + " and b.id = :id", tenant(tenantId).and("id", id)).stream().findFirst();
    }

    /** Every row of the same batch (all branches and MRPs), the given one included. */
    public List<Batch> sameBatch(UUID tenantId, Batch batch) {
        return query(SELECT + " and b.item_id = :itemId and b.batch_no = :batchNo and b.expiry_date = :expiry"
                + " order by br.name, b.mrp, b.id", same(tenantId, batch));
    }

    public long countMovements(UUID tenantId, UUID batchId) {
        return db.count(
                "select count(*) from inventory_movement where tenant_id = :tenantId and batch_id = :batchId",
                tenant(tenantId).and("batchId", batchId));
    }

    /** Latest first. The document number is known for stock adjustments, the only writer so far. */
    public List<Movement> movements(UUID tenantId, UUID batchId, int offset, int limit) {
        return db.list("""
                select mv.id, mv.occurred_at, mv.movement_type, mv.qty_change, mv.source_type, a.doc_no as source_no
                  from inventory_movement mv
                  left join stock_adjustment a on mv.source_type = 'STOCK_ADJUSTMENT' and a.tenant_id = mv.tenant_id
                       and a.id = mv.source_id
                 where mv.tenant_id = :tenantId and mv.batch_id = :batchId
                 order by mv.occurred_at desc, mv.id desc offset :offset limit :limit""",
                tenant(tenantId).and("batchId", batchId).and("offset", offset).and("limit", limit),
                row -> new Movement(row.uuid("id"), row.instant("occurred_at"),
                        row.text("movement_type"), row.decimal("qty_change"), row.text("source_type"),
                        row.text("source_no")));
    }

    private List<Batch> query(String sql, SqlValues p) {
        return db.list(sql, p, row -> new Batch(row.uuid("id"),
                row.uuid("item_id"), row.text("item_code"), row.text("item_name"),
                row.uuid("branch_id"), row.text("branch_name"), row.text("batch_no"),
                row.day("mfg_date"), row.day("expiry_date"),
                row.decimal("mrp"), row.decimal("ptr"), row.decimal("purchase_rate"),
                row.decimal("landed_cost"), row.decimal("qty"), row.text("status"),
                row.text("block_reason"), row.count("version"), row.uuid("batch_category_id"),
                row.text("category_code"), row.text("category_name")));
    }

    private static SqlValues tenant(UUID tenantId) {
        return SqlValues.of("tenantId", tenantId);
    }

    private static SqlValues same(UUID tenantId, Batch b) {
        return tenant(tenantId).and("itemId", b.itemId()).and("batchNo", b.batchNo())
                .and("expiry", b.expiryDate());
    }
}
