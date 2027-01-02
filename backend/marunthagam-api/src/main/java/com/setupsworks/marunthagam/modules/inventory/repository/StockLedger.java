package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.stereotype.Repository;

/**
 * The only writer of stock: every change is one insert-only {@code inventory_movement} row and its batch's
 * {@code stock_balance}, always together and inside the caller's transaction. Plain statements, not entities: a balance
 * may only move by what is still there, which the database decides in the one statement that changes it. A caller with
 * several batches goes in batch id order, so two documents can't wait for each other.
 */
@Repository
public class StockLedger {

    /** The document a movement belongs to, and who posted it when. */
    public record Posting(UUID tenantId, UUID branchId, String movementType, String sourceType, UUID sourceId, UUID by, Instant at) {
    }

    /** What identifies a batch ({@code itemId}, {@code batchNo}, {@code expiry}, {@code mrp}) and its other prices. */
    public record BatchPrices(UUID itemId, String batchNo, LocalDate expiry, BigDecimal mrp, BigDecimal ptr, BigDecimal pts,
            BigDecimal sellingRate, BigDecimal purchaseRate, BigDecimal landedCost) {
    }

    /** A batch whose balance row is locked ({@code unitCost}: landed cost, else purchase rate, else 0). Its quantity on hand cannot change until the transaction ends. */
    public record LockedBatch(UUID id, UUID branchId, UUID itemId, String batchNo, LocalDate expiryDate, BigDecimal mrp, BigDecimal unitCost,
            String status, BigDecimal qty) {
    }

    /** What a document put into a batch. */
    public record Received(UUID batchId, UUID lineId, BigDecimal qty) {
    }

    private static final String INSERT_BATCH = """
            insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, ptr, pts, selling_rate,
                               purchase_rate, landed_cost, created_at, created_by, updated_at, updated_by)
            values (:id, :tenantId, :branchId, :itemId, :batchNo, :expiry, :mrp, :ptr, :pts, :selling, :rate, :landed,
                    :at, :by, :at, :by)""";

    private static final String OR_EXISTING = """

            on conflict (tenant_id, branch_id, item_id, batch_no, expiry_date, mrp) do update
               set updated_at = excluded.updated_at, updated_by = excluded.updated_by, version = batch.version + 1""";

    private final NativeSql db;

    StockLedger(NativeSql db) {
        this.db = db;
    }

    // ------------------------------------------------------------------ batches

    /** The batch of that identity at the branch, created when new. {@code newPrices}: an existing one takes these prices too. */
    public UUID batch(Posting p, BatchPrices b, boolean newPrices) {
        return db.one(INSERT_BATCH + OR_EXISTING + (newPrices ? """
                , ptr = excluded.ptr, pts = excluded.pts, selling_rate = excluded.selling_rate,
                  purchase_rate = excluded.purchase_rate, landed_cost = excluded.landed_cost""" : "") + " returning id",
                values(Uuids.v7(), p, b), row -> row.uuid(0));
    }

    /** A batch that is not there yet, under the id it is to have: fails when the branch already has it. */
    private void newBatch(UUID id, Posting p, BatchPrices b) {
        db.run(INSERT_BATCH, values(id, p, b));
    }

    /** Stock the shop already had: a new batch with its OPENING movement. Answers the batch's id. */
    public UUID opening(UUID tenantId, UUID branchId, BatchPrices b, BigDecimal qty, UUID by, Instant at) {
        UUID id = Uuids.v7();
        Posting p = new Posting(tenantId, branchId, "OPENING", "OPENING_IMPORT", id, by, at);
        newBatch(id, p, b);
        add(p, id, qty, null);
        return id;
    }

    private static SqlValues values(UUID id, Posting p, BatchPrices b) {
        return by(p).and("id", id).and("branchId", p.branchId()).and("itemId", b.itemId()).and("batchNo", b.batchNo())
                .and("expiry", b.expiry()).and("mrp", b.mrp()).and("ptr", b.ptr()).and("pts", b.pts())
                .and("selling", b.sellingRate()).and("rate", b.purchaseRate()).and("landed", b.landedCost());
    }

    // ------------------------------------------------------------------ movements

    /** Adds to the batch, which may have no balance row yet. */
    public void add(Posting p, UUID batchId, BigDecimal qty, UUID lineId) {
        db.run("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, created_by, updated_at, updated_by)
                values (:batchId, :tenantId, :branchId, :qty, :at, :by, :at, :by)
                on conflict (batch_id) do update set qty = stock_balance.qty + excluded.qty,
                       updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                       version = stock_balance.version + 1""",
                by(p).and("branchId", p.branchId()).and("batchId", batchId).and("qty", qty));
        record(p, batchId, qty, lineId, null, null);
    }

    /** Changes the batch by a signed quantity; false, and nothing is written, when it doesn't hold that much. */
    public boolean change(Posting p, UUID batchId, BigDecimal change, UUID lineId) {
        int changed = db.run("""
                update stock_balance set qty = qty + :change, updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and branch_id = :branchId and batch_id = :batchId and qty + :change >= 0""",
                by(p).and("branchId", p.branchId()).and("batchId", batchId).and("change", change));
        if (changed != 1) {
            return false;
        }
        record(p, batchId, change, lineId, null, null);
        return true;
    }

    public boolean take(Posting p, UUID batchId, BigDecimal qty, UUID lineId) {
        return change(p, batchId, qty.negate(), lineId);
    }

    /**
     * Takes {@code qty}, or what is left when that is short by no more than {@code slack}; false, and nothing is written,
     * when it is short by more or nothing is left.
     */
    public boolean takeNearly(Posting p, UUID batchId, BigDecimal qty, BigDecimal slack, UUID lineId, String reason) {
        List<BigDecimal> taken = db.list("""
                with held as (
                    select batch_id, qty from stock_balance
                     where tenant_id = :tenantId and branch_id = :branchId and batch_id = :batchId for update
                )
                update stock_balance s set qty = s.qty - least(s.qty, :qty), updated_at = :at, updated_by = :by,
                       version = s.version + 1
                  from held
                 where s.batch_id = held.batch_id and s.tenant_id = :tenantId and held.qty + :slack >= :qty
                   and held.qty > 0
                returning least(held.qty, :qty) as taken""",
                by(p).and("branchId", p.branchId()).and("batchId", batchId).and("qty", qty).and("slack", slack), row -> row.decimal(0));
        if (taken.isEmpty() || taken.getFirst().signum() <= 0) {
            return false;
        }
        record(p, batchId, taken.getFirst().negate(), lineId, null, reason);
        return true;
    }

    /** One half of a move between two warehouses of a branch (null = not assigned): the branch's balance stays as it is. */
    public void relocate(Posting p, UUID batchId, BigDecimal change, UUID warehouseId) {
        record(p, batchId, change, null, warehouseId, null);
    }

    private void record(Posting p, UUID batchId, BigDecimal change, UUID lineId, UUID warehouseId, String reason) {
        db.run("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, warehouse_id, qty_change, movement_type,
                       source_type, source_id, source_line_id, reason, occurred_at, created_at, created_by)
                values (:id, :tenantId, :branchId, :batchId, :warehouseId, :change, :type, :sourceType, :sourceId, :lineId,
                        :reason, :at, :at, :by)""",
                by(p).and("id", Uuids.v7()).and("branchId", p.branchId()).and("batchId", batchId).and("warehouseId", warehouseId)
                        .and("change", change).and("type", p.movementType()).and("sourceType", p.sourceType())
                        .and("sourceId", p.sourceId()).and("lineId", lineId).and("reason", reason));
    }

    /** What the document put into stock, in batch order. */
    public List<Received> received(UUID tenantId, String sourceType, UUID sourceId) {
        return db.list("""
                select batch_id, source_line_id, qty_change from inventory_movement
                 where tenant_id = :tenantId and source_type = :type and source_id = :source and qty_change > 0
                 order by batch_id""", SqlValues.of("tenantId", tenantId).and("type", sourceType).and("source", sourceId),
                row -> new Received(row.uuid("batch_id"), row.uuid("source_line_id"), row.decimal("qty_change")));
    }

    // ------------------------------------------------------------------ locks

    /**
     * Locks the balances of these batches, in batch id order, until the transaction ends. A batch without a balance row
     * gets one (0 on hand) first. Another tenant's batch is simply not in the answer.
     */
    public List<LockedBatch> lock(UUID tenantId, Collection<UUID> batchIds, UUID by, Instant at) {
        if (batchIds.isEmpty()) {
            return List.of();
        }
        db.run("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, created_by, updated_at, updated_by)
                select b.id, b.tenant_id, b.branch_id, 0, :at, :by, :at, :by
                  from batch b where b.tenant_id = :tenantId and b.id in (:ids)
                on conflict (batch_id) do nothing""",
                SqlValues.of("tenantId", tenantId).and("ids", batchIds).and("by", by).and("at", at));
        return db.list("""
                select b.id, b.branch_id, b.item_id, b.batch_no, b.expiry_date, b.mrp, b.status, s.qty,
                       coalesce(b.landed_cost, b.purchase_rate, 0) as unit_cost
                  from stock_balance s join batch b on b.tenant_id = s.tenant_id and b.id = s.batch_id
                 where s.tenant_id = :tenantId and s.batch_id in (:ids)
                 order by s.batch_id for update of s""", SqlValues.of("tenantId", tenantId).and("ids", batchIds),
                row -> new LockedBatch(row.uuid("id"), row.uuid("branch_id"), row.uuid("item_id"), row.text("batch_no"), row.day("expiry_date"),
                        row.decimal("mrp"), row.decimal("unit_cost"), row.text("status"), row.decimal("qty")));
    }

    /** Locks those of the batches that are at the branch; a batch of another branch is not in the answer. */
    public Map<UUID, LockedBatch> lockAt(UUID tenantId, UUID branchId, Stream<UUID> batchIds, UUID by, Instant at) {
        return lock(tenantId, batchIds.filter(Objects::nonNull).distinct().toList(), by, at).stream()
                .filter(b -> b.branchId().equals(branchId)).collect(Collectors.toMap(LockedBatch::id, b -> b));
    }

    private static SqlValues by(Posting p) {
        return SqlValues.of("tenantId", p.tenantId()).and("by", p.by()).and("at", p.at());
    }
}
