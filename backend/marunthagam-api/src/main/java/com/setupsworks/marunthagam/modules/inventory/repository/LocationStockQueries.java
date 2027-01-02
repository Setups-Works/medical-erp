package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/**
 * Stock by location (MKT-06). A location's stock is the sum of its ledger rows ({@code inventory_movement.warehouse_id};
 * null = not assigned to a warehouse).
 */
@Repository
public class LocationStockQueries {

    /** What narrows the list; branch, warehouse and search may be null. {@code unassigned} = only stock with no warehouse. */
    public record Filter(UUID tenantId, UUID branchId, UUID warehouseId, boolean unassigned, String search) {
    }

    public record Row(UUID batchId, String batchNo, LocalDate expiryDate, UUID itemId, String itemCode,
            String itemName, UUID branchId, String branchName, UUID warehouseId, String warehouseCode,
            String warehouseName, boolean coldRoom, BigDecimal qty) {
    }

    /** One location's total over the filter (without the warehouse part), {@code warehouseId} null = not assigned. */
    public record LocationTotal(UUID warehouseId, String warehouseCode, String warehouseName, BigDecimal qty,
            long batches) {
    }

    public record BatchInfo(UUID id, UUID branchId, String batchNo) {
    }

    public record WarehouseInfo(UUID id, UUID branchId, String name, boolean active) {
    }

    private static final String FROM = """
              from inventory_movement mv
              join batch b on b.tenant_id = mv.tenant_id and b.id = mv.batch_id
              join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
              join branch br on br.tenant_id = mv.tenant_id and br.id = mv.branch_id
              left join warehouse w on w.tenant_id = mv.tenant_id and w.id = mv.warehouse_id
             where mv.tenant_id = :tenantId""";

    private final NativeSql db;

    LocationStockQueries(NativeSql db) {
        this.db = db;
    }

    public List<Row> page(Filter f, int offset, int limit) {
        SqlValues p = params(f).and("offset", offset).and("limit", limit);
        return db.list("""
                select mv.batch_id, b.batch_no, b.expiry_date, b.item_id, m.code as item_code, m.name as item_name,
                       mv.branch_id, br.name as branch_name, mv.warehouse_id, w.code as warehouse_code,
                       w.name as warehouse_name, coalesce(w.cold_room, false) as cold_room,
                       sum(mv.qty_change) as qty """
                + FROM + where(f) + """

                 group by mv.batch_id, b.batch_no, b.expiry_date, b.item_id, m.code, m.name, mv.branch_id, br.name,
                          mv.warehouse_id, w.code, w.name, w.cold_room
                having sum(mv.qty_change) <> 0
                 order by m.name, b.expiry_date, b.batch_no, w.name nulls first, mv.batch_id
                offset :offset limit :limit""", p,
                row -> new Row(row.uuid("batch_id"), row.text("batch_no"),
                        row.day("expiry_date"), row.uuid("item_id"),
                        row.text("item_code"), row.text("item_name"), row.uuid("branch_id"),
                        row.text("branch_name"), row.uuid("warehouse_id"),
                        row.text("warehouse_code"), row.text("warehouse_name"), row.flag("cold_room"),
                        row.decimal("qty")));
    }

    public long count(Filter f) {
        return db.count("""
                select count(*) from (select 1 """ + FROM + where(f) + """

                 group by mv.batch_id, mv.warehouse_id having sum(mv.qty_change) <> 0) x""", params(f));
    }

    /** Per location over the same filter but ignoring the warehouse part, so every tab can show its total. */
    public List<LocationTotal> totals(Filter f) {
        Filter all = new Filter(f.tenantId(), f.branchId(), null, false, f.search());
        return db.list("""
                select x.warehouse_id, w.code, w.name, sum(x.qty) as qty, count(*) as batches
                  from (select mv.batch_id, mv.warehouse_id, sum(mv.qty_change) as qty """ + FROM + where(all) + """

                         group by mv.batch_id, mv.warehouse_id having sum(mv.qty_change) <> 0) x
                  left join warehouse w on w.tenant_id = :tenantId and w.id = x.warehouse_id
                 group by x.warehouse_id, w.code, w.name
                 order by w.name nulls first""", params(all),
                row -> new LocationTotal(row.uuid("warehouse_id"), row.text("code"),
                        row.text("name"), row.decimal("qty"), row.count("batches")));
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return db.count("select count(*) from branch where tenant_id = :tenantId and id = :branchId",
                SqlValues.of("tenantId", tenantId).and("branchId", branchId)) > 0;
    }

    public Optional<BatchInfo> batch(UUID tenantId, UUID batchId) {
        return db.list("select id, branch_id, batch_no from batch where tenant_id = :tenantId and id = :id",
                SqlValues.of("tenantId", tenantId).and("id", batchId),
                row -> new BatchInfo(row.uuid("id"), row.uuid("branch_id"),
                        row.text("batch_no"))).stream().findFirst();
    }

    public Optional<WarehouseInfo> warehouse(UUID tenantId, UUID id) {
        return db.list("""
                select id, branch_id, name, is_active from warehouse where tenant_id = :tenantId and id = :id""",
                SqlValues.of("tenantId", tenantId).and("id", id),
                row -> new WarehouseInfo(row.uuid("id"), row.uuid("branch_id"),
                        row.text("name"), row.flag("is_active"))).stream().findFirst();
    }

    /** What the location holds of the batch right now (null warehouse = not assigned). */
    public BigDecimal onHand(UUID tenantId, UUID batchId, UUID warehouseId) {
        return db.one("""
                select coalesce(sum(qty_change), 0) from inventory_movement
                 where tenant_id = :tenantId and batch_id = :batchId and warehouse_id is not distinct from :warehouseId""",
                SqlValues.of("tenantId", tenantId).and("batchId", batchId)
                        .and("warehouseId", warehouseId), row -> row.decimal(0));
    }

    private static String where(Filter f) {
        StringBuilder sql = new StringBuilder();
        if (f.branchId() != null) {
            sql.append(" and mv.branch_id = :branchId");
        }
        if (f.warehouseId() != null) {
            sql.append(" and mv.warehouse_id = :warehouseId");
        } else if (f.unassigned()) {
            sql.append(" and mv.warehouse_id is null");
        }
        if (f.search() != null) {
            sql.append(" and (lower(m.name) like :pattern escape '!' or lower(m.code) like :pattern escape '!'"
                    + " or lower(b.batch_no) like :pattern escape '!')");
        }
        return sql.toString();
    }

    private static SqlValues params(Filter f) {
        SqlValues p = SqlValues.of("tenantId", f.tenantId());
        if (f.branchId() != null) {
            p.and("branchId", f.branchId());
        }
        if (f.warehouseId() != null) {
            p.and("warehouseId", f.warehouseId());
        }
        if (f.search() != null) {
            p.and("pattern", SearchText.contains(f.search()));
        }
        return p;
    }
}
