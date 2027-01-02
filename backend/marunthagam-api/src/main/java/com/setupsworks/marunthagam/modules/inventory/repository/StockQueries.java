package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockView;

import org.springframework.stereotype.Repository;

/**
 * Read side of the stock ledger: plain JDBC, every value a bound parameter, only fixed clause text is joined. Runs
 * under the caller's RLS tenant and filters on {@code tenant_id} as well so the tenant-leading indexes are used.
 *
 * <p>Quantity on hand is the derived {@code stock_balance.qty} (a batch with no balance row counts as 0). A batch is
 * valued at qty x (landed_cost, else purchase_rate) rounded to 4 dp, per batch, so the lines add up to the totals; the
 * same rule as {@code StockRules.batchValue}. The expiry window arrives as two dates ({@code today}, {@code nearLimit})
 * computed from configuration; no threshold is written here.
 */
@Repository
public class StockQueries {

    public record ItemHeader(UUID id, String code, String name) {
    }

    public record StockRow(UUID itemId, String itemCode, String itemName, BigDecimal onHand, long batchCount,
            BigDecimal stockValue, LocalDate earliestExpiry, long expiredBatches, long nearExpiryBatches,
            String racks) {
    }

    public record Totals(BigDecimal value, BigDecimal qty, long itemCount) {
    }

    public record BatchRow(UUID id, UUID branchId, String branchName, String batchNo, LocalDate mfgDate,
            LocalDate expiryDate, BigDecimal mrp, BigDecimal ptr, BigDecimal purchaseRate, BigDecimal landedCost,
            BigDecimal qty, String status) {
    }

    /** A batch for the adjustment form's picker: any batch, with or without stock. */
    public record PickRow(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo, UUID branchId,
            String branchName, LocalDate expiryDate, BigDecimal mrp, BigDecimal qty, String status) {
    }

    public record MovementRow(UUID id, Instant occurredAt, String movementType, BigDecimal qtyChange, UUID batchId,
            String batchNo, UUID branchId, String sourceType, UUID sourceId) {
    }

    /** One batch on the Batch stock list (INV-01), with its medicine and branch. */
    public record BatchStockRow(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId,
            String branchName, String batchNo, LocalDate mfgDate, LocalDate expiryDate, BigDecimal mrp, BigDecimal ptr,
            BigDecimal purchaseRate, BigDecimal landedCost, BigDecimal qty, String status) {
    }

    public record BatchTotals(BigDecimal value, BigDecimal qty, long batchCount) {
    }

    public record BranchOption(UUID id, String code, String name) {
    }

    /** Tenant-wide headline numbers for the Inventory dashboard. */
    public record Figures(BigDecimal stockValue, long nearExpiryBatches, long expiredBatches) {
    }

    static final String VALUE = "round(coalesce(s.qty, 0) * coalesce(b.landed_cost, b.purchase_rate, 0), 4)";

    static final String BATCHES_WITH_STOCK = "coalesce(s.qty, 0) > 0";

    private static final String EXPIRED = BATCHES_WITH_STOCK + " and b.expiry_date < :today";

    private static final String NEAR = BATCHES_WITH_STOCK + " and b.expiry_date >= :today and b.expiry_date <= :nearLimit";

    /** One row per medicine over its batches (optionally one branch). {@code %s} = filters, {@code %s} = having. */
    private static final String PER_ITEM = """
            select m.id, m.code, m.name, coalesce(sum(coalesce(s.qty, 0)), 0) as on_hand,
                   count(*) filter (where %s) as batch_count,
                   coalesce(sum(%s), 0) as stock_value,
                   min(b.expiry_date) filter (where %s) as earliest_expiry,
                   count(*) filter (where %s) as expired_batches,
                   count(*) filter (where %s) as near_batches
              from item m
              join batch b on b.tenant_id = m.tenant_id and b.item_id = m.id
              left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
             where m.tenant_id = :tenantId%s
             group by m.id, m.code, m.name%s""";

    private final NativeSql db;

    StockQueries(NativeSql db) {
        this.db = db;
    }

    public Optional<ItemHeader> item(UUID tenantId, UUID itemId) {
        return db.list("select id, code, name from item where tenant_id = :tenantId and id = :itemId",
                SqlValues.of("tenantId", tenantId).and("itemId", itemId),
                row -> new ItemHeader(row.uuid("id"), row.text("code"), row.text("name")))
                .stream().findFirst();
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return db.count("select count(*) from branch where tenant_id = :tenantId and id = :branchId",
                SqlValues.of("tenantId", tenantId).and("branchId", branchId)) > 0;
    }

    /** Count and totals of the whole filtered set (not just the page). */
    public Totals totals(UUID tenantId, UUID branchId, String search, StockView view, LocalDate today,
            LocalDate nearLimit) {
        SqlValues p = scope(tenantId, branchId, search, today, nearLimit);
        return db.one("select coalesce(sum(g.stock_value), 0) as v, coalesce(sum(g.on_hand), 0) as q, "
                + "count(*) as n from (" + perItem(branchId, search, view) + ") g", p,
                row -> new Totals(row.decimal("v"), row.decimal("q"), row.count("n")));
    }

    /** By medicine name; ties by id so pages never overlap. */
    public List<StockRow> page(UUID tenantId, UUID branchId, String search, StockView view, LocalDate today,
            LocalDate nearLimit, int offset, int limit) {
        SqlValues p = scope(tenantId, branchId, search, today, nearLimit).and("offset", offset)
                .and("limit", limit);
        return db.list("select g.*, (select string_agg(distinct r.code, ', ') from item_rack k join rack r on r.id = k.rack_id "
                + "and r.tenant_id = k.tenant_id where k.tenant_id = :tenantId and k.item_id = g.id"
                + (branchId == null ? "" : " and k.branch_id = :branchId") + ") as racks from (" + perItem(branchId, search, view)
                + ") g order by lower(g.name), g.id offset :offset limit :limit", p,
                row -> new StockRow(row.uuid("id"), row.text("code"), row.text("name"),
                        row.decimal("on_hand"), row.count("batch_count"), row.decimal("stock_value"),
                        row.day("earliest_expiry"), row.count("expired_batches"),
                        row.count("near_batches"), row.text("racks")));
    }

    /** Batches of one medicine, earliest expiry first (the order stock should be used in). */
    public List<BatchRow> batches(UUID tenantId, UUID itemId, UUID branchId, boolean includeEmpty) {
        SqlValues p = SqlValues.of("tenantId", tenantId).and("itemId", itemId);
        String where = "";
        if (branchId != null) {
            where += " and b.branch_id = :branchId";
            p.and("branchId", branchId);
        }
        if (!includeEmpty) {
            where += " and " + BATCHES_WITH_STOCK;
        }
        return db.list("""
                select b.id, b.branch_id, br.name as branch_name, b.batch_no, b.mfg_date, b.expiry_date, b.mrp, b.ptr,
                       b.purchase_rate, b.landed_cost, coalesce(s.qty, 0) as qty, b.status
                  from batch b
                  join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
                  left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
                 where b.tenant_id = :tenantId and b.item_id = :itemId""" + where
                + " order by b.expiry_date, lower(b.batch_no), b.id", p,
                row -> new BatchRow(row.uuid("id"), row.uuid("branch_id"),
                        row.text("branch_name"), row.text("batch_no"),
                        row.day("mfg_date"), row.day("expiry_date"),
                        row.decimal("mrp"), row.decimal("ptr"), row.decimal("purchase_rate"),
                        row.decimal("landed_cost"), row.decimal("qty"), row.text("status")));
    }

    private static final String PICK_FROM = """
              from batch b
              join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
              join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
              left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
             where b.tenant_id = :tenantId""";

    /** {@code expiredBefore} set = only batches that expired before that day and still have stock. */
    private static String pickFilters(UUID branchId, String search, LocalDate expiredBefore) {
        return (branchId == null ? "" : " and b.branch_id = :branchId")
                + (expiredBefore == null ? "" : " and b.expiry_date < :today and coalesce(s.qty, 0) > 0")
                + (search == null ? "" : " and (lower(m.name) like :pattern escape '!' or lower(m.code) like :pattern "
                        + "escape '!' or lower(b.batch_no) like :pattern escape '!')");
    }

    public long countPickable(UUID tenantId, UUID branchId, String search, LocalDate expiredBefore) {
        SqlValues p = scope(tenantId, branchId, search, expiredBefore == null ? LocalDate.EPOCH : expiredBefore,
                LocalDate.EPOCH);
        return db.count("select count(*)" + PICK_FROM + pickFilters(branchId, search, expiredBefore), p);
    }

    /** By medicine name, then earliest expiry; ties by id so pages never overlap. */
    public List<PickRow> pickable(UUID tenantId, UUID branchId, String search, LocalDate expiredBefore, int offset,
            int limit) {
        SqlValues p = scope(tenantId, branchId, search, expiredBefore == null ? LocalDate.EPOCH : expiredBefore,
                LocalDate.EPOCH).and("offset", offset).and("limit", limit);
        return db.list("""
                select b.id, b.item_id, m.code, m.name, b.batch_no, b.branch_id, br.name as branch_name,
                       b.expiry_date, b.mrp, coalesce(s.qty, 0) as qty, b.status"""
                + PICK_FROM + pickFilters(branchId, search, expiredBefore)
                + " order by lower(m.name), b.expiry_date, lower(b.batch_no), b.id offset :offset limit :limit", p,
                row -> new PickRow(row.uuid("id"), row.uuid("item_id"),
                        row.text("code"), row.text("name"), row.text("batch_no"),
                        row.uuid("branch_id"), row.text("branch_name"),
                        row.day("expiry_date"), row.decimal("mrp"),
                        row.decimal("qty"), row.text("status")));
    }

    public long countMovements(UUID tenantId, UUID itemId, UUID branchId) {
        SqlValues p = movementScope(tenantId, itemId, branchId);
        return db.count("select count(*) " + MOVEMENT_FROM + movementBranch(branchId), p);
    }

    private static final String MOVEMENT_FROM = """
              from inventory_movement mv
              join batch b on b.tenant_id = mv.tenant_id and b.id = mv.batch_id
             where mv.tenant_id = :tenantId and b.item_id = :itemId""";

    /** Latest first; ties by id (UUIDv7, time-ordered) so pages never overlap. */
    public List<MovementRow> movements(UUID tenantId, UUID itemId, UUID branchId, int offset, int limit) {
        SqlValues p = movementScope(tenantId, itemId, branchId).and("offset", offset)
                .and("limit", limit);
        return db.list("""
                select mv.id, mv.occurred_at, mv.movement_type, mv.qty_change, mv.batch_id, b.batch_no, mv.branch_id,
                       mv.source_type, mv.source_id """ + MOVEMENT_FROM + movementBranch(branchId)
                + " order by mv.occurred_at desc, mv.id desc offset :offset limit :limit", p,
                row -> new MovementRow(row.uuid("id"),
                        row.instant("occurred_at"), row.text("movement_type"),
                        row.decimal("qty_change"), row.uuid("batch_id"), row.text("batch_no"),
                        row.uuid("branch_id"), row.text("source_type"),
                        row.uuid("source_id")));
    }

    /** Stock value and the batches with stock that are near expiry or expired, over all the tenant's branches. */
    public Figures figures(UUID tenantId, LocalDate today, LocalDate nearLimit) {
        return db.one("select coalesce(sum(" + VALUE + "), 0) as stock_value, count(*) filter (where "
                + NEAR + ") as near_batches, count(*) filter (where " + EXPIRED + ") as expired_batches "
                + "from batch b left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id "
                + "where b.tenant_id = :tenantId",
                SqlValues.of("tenantId", tenantId).and("today", today)
                        .and("nearLimit", nearLimit),
                row -> new Figures(row.decimal("stock_value"), row.count("near_batches"),
                        row.count("expired_batches")));
    }

    /** Count and totals of the whole filtered batch set (not just the page). */
    public BatchTotals batchTotals(UUID tenantId, UUID branchId, String search, StockView view, BatchStatus status,
            LocalDate today, LocalDate nearLimit) {
        SqlValues p = batchScope(tenantId, branchId, search, status, today, nearLimit);
        return db.one("select coalesce(sum(" + VALUE + "), 0) as v, coalesce(sum(coalesce(s.qty, 0)), 0) "
                + "as q, count(*) as n " + BATCH_FROM + batchFilters(branchId, search, view, status), p,
                row -> new BatchTotals(row.decimal("v"), row.decimal("q"), row.count("n")));
    }

    /** Earliest expiry first (the order stock should be used in), then medicine and batch no; ties by id. */
    public List<BatchStockRow> batchPage(UUID tenantId, UUID branchId, String search, StockView view,
            BatchStatus status, LocalDate today, LocalDate nearLimit, int offset, int limit) {
        SqlValues p = batchScope(tenantId, branchId, search, status, today, nearLimit)
                .and("offset", offset).and("limit", limit);
        return db.list("""
                select b.id, m.id as item_id, m.code as item_code, m.name as item_name, b.branch_id,
                       br.name as branch_name, b.batch_no, b.mfg_date, b.expiry_date, b.mrp, b.ptr, b.purchase_rate,
                       b.landed_cost, coalesce(s.qty, 0) as qty, b.status """ + BATCH_FROM
                + batchFilters(branchId, search, view, status)
                + " order by b.expiry_date, lower(m.name), lower(b.batch_no), b.id offset :offset limit :limit", p,
                row -> new BatchStockRow(row.uuid("id"), row.uuid("item_id"),
                        row.text("item_code"), row.text("item_name"), row.uuid("branch_id"),
                        row.text("branch_name"), row.text("batch_no"),
                        row.day("mfg_date"), row.day("expiry_date"),
                        row.decimal("mrp"), row.decimal("ptr"), row.decimal("purchase_rate"),
                        row.decimal("landed_cost"), row.decimal("qty"), row.text("status")));
    }

    /** The tenant's branches by name, for the branch filter of the stock screens. */
    public List<BranchOption> branches(UUID tenantId) {
        return db.list("select id, code, name from branch where tenant_id = :tenantId order by lower(name), id",
                SqlValues.of("tenantId", tenantId),
                row -> new BranchOption(row.uuid("id"), row.text("code"), row.text("name")));
    }

    private static final String BATCH_FROM = """
              from batch b
              join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
              join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
              left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
             where b.tenant_id = :tenantId""";

    private static String batchFilters(UUID branchId, String search, StockView view, BatchStatus status) {
        String where = (branchId == null ? "" : " and b.branch_id = :branchId")
                + (status == null ? "" : " and b.status = :status")
                + (search == null ? "" : " and (lower(m.name) like :pattern escape '!' or lower(m.code) like "
                        + ":pattern escape '!' or lower(b.batch_no) like :pattern escape '!')");
        return where + switch (view) {
            case ALL -> "";
            case IN_STOCK -> " and " + BATCHES_WITH_STOCK;
            case NEAR_EXPIRY -> " and " + NEAR;
            case EXPIRED -> " and " + EXPIRED;
        };
    }

    private static SqlValues batchScope(UUID tenantId, UUID branchId, String search, BatchStatus status,
            LocalDate today, LocalDate nearLimit) {
        SqlValues p = scope(tenantId, branchId, search, today, nearLimit);
        if (status != null) {
            p.and("status", status.name());
        }
        return p;
    }

    private static String perItem(UUID branchId, String search, StockView view) {
        String filters = (branchId == null ? "" : " and b.branch_id = :branchId")
                + (search == null ? "" : " and (lower(m.name) like :pattern escape '!' or lower(m.code) like :pattern escape '!')");
        String having = switch (view) {
            case ALL -> "";
            case IN_STOCK -> " having sum(coalesce(s.qty, 0)) > 0";
            case NEAR_EXPIRY -> " having count(*) filter (where " + NEAR + ") > 0";
            case EXPIRED -> " having count(*) filter (where " + EXPIRED + ") > 0";
        };
        return PER_ITEM.formatted(BATCHES_WITH_STOCK, VALUE, BATCHES_WITH_STOCK, EXPIRED, NEAR, filters, having);
    }

    private static SqlValues scope(UUID tenantId, UUID branchId, String search, LocalDate today,
            LocalDate nearLimit) {
        SqlValues p = SqlValues.of("tenantId", tenantId).and("today", today)
                .and("nearLimit", nearLimit);
        if (branchId != null) {
            p.and("branchId", branchId);
        }
        if (search != null) {
            p.and("pattern", SearchText.contains(search));
        }
        return p;
    }

    private static SqlValues movementScope(UUID tenantId, UUID itemId, UUID branchId) {
        SqlValues p = SqlValues.of("tenantId", tenantId).and("itemId", itemId);
        if (branchId != null) {
            p.and("branchId", branchId);
        }
        return p;
    }

    private static String movementBranch(UUID branchId) {
        return branchId == null ? "" : " and mv.branch_id = :branchId";
    }
}
