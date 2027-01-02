package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.inventory.dto.request.LowStockView;

import org.springframework.stereotype.Repository;

/**
 * Reorder levels ({@code item_branch_setting}) and the Low stock list. On hand
 * is the sum of {@code stock_balance.qty} over the medicine's batches in that branch (0 with no batches). The state
 * tests ({@link #OUT}, {@link #LOW}) repeat {@code ReorderRules.state} because the list filters, counts and pages in SQL.
 */
@Repository
public class ReorderLevelQueries {

    public record Level(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            BigDecimal minQty, BigDecimal maxQty, BigDecimal reorderQty, Instant updatedAt, long version) {
    }

    public record LowRow(UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            BigDecimal onHand, BigDecimal minQty, BigDecimal maxQty, BigDecimal reorderQty) {
    }

    public record Counts(long low, long out, long levelsSet) {
    }

    public record Page<T>(List<T> rows, long total) {
    }

    private static final String FROM = """
              from item_branch_setting s
              join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
              join branch br on br.tenant_id = s.tenant_id and br.id = s.branch_id
              left join (select sb.branch_id, b.item_id, sum(sb.qty) as qty
                           from stock_balance sb
                           join batch b on b.tenant_id = sb.tenant_id and b.id = sb.batch_id
                          where sb.tenant_id = :tenantId
                          group by sb.branch_id, b.item_id) oh
                     on oh.branch_id = s.branch_id and oh.item_id = s.item_id
             where s.tenant_id = :tenantId""";

    private static final String ON_HAND = "coalesce(oh.qty, 0)";

    private static final String OUT = ON_HAND + " <= 0";

    private static final String LOW = ON_HAND + " > 0 and " + ON_HAND + " <= s.min_qty";

    private final NativeSql db;

    ReorderLevelQueries(NativeSql db) {
        this.db = db;
    }

    // ------------------------------------------------------------------ levels

    private static final String LEVEL_SELECT = "select s.id, s.item_id, m.code, m.name, s.branch_id, br.name as branch_name, "
            + "s.min_qty, s.max_qty, s.reorder_qty, s.updated_at, s.version";

    private static Level level(SqlRow row) {
        return new Level(row.uuid("id"), row.uuid("item_id"), row.text("code"),
                row.text("name"), row.uuid("branch_id"), row.text("branch_name"),
                row.decimal("min_qty"), row.decimal("max_qty"), row.decimal("reorder_qty"),
                row.instant("updated_at"), row.count("version"));
    }

    public Page<Level> levels(UUID tenantId, UUID branchId, String search, int offset, int limit) {
        SqlValues p = scope(tenantId, branchId, search);
        String where = filters(branchId, search);
        long total = db.count("select count(*)" + FROM + where, p);
        List<Level> rows = db.list(LEVEL_SELECT + FROM + where
                + " order by lower(m.name), lower(br.name), s.id offset :offset limit :limit",
                p.and("offset", offset).and("limit", limit), row -> level(row));
        return new Page<>(rows, total);
    }

    public Optional<Level> find(UUID tenantId, UUID branchId, UUID itemId) {
        return db.list(LEVEL_SELECT + """
                  from item_branch_setting s
                  join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
                  join branch br on br.tenant_id = s.tenant_id and br.id = s.branch_id
                 where s.tenant_id = :tenantId and s.branch_id = :branchId and s.item_id = :itemId""",
                SqlValues.of("tenantId", tenantId).and("branchId", branchId)
                        .and("itemId", itemId),
                row -> level(row)).stream().findFirst();
    }

    // ------------------------------------------------------------------ low stock

    /** Low, out and total levels over the filter (not the view), so every tab can show its count. */
    public Counts counts(UUID tenantId, UUID branchId, String search) {
        return db.one("select count(*) filter (where " + LOW + ") as low, count(*) filter (where " + OUT
                + ") as out, count(*) as set_count" + FROM + filters(branchId, search),
                scope(tenantId, branchId, search),
                row -> new Counts(row.count("low"), row.count("out"), row.count("set_count")));
    }

    /** Medicines below their level in the whole tenant (the Inventory dashboard tile): low plus out. */
    public long needingReorder(UUID tenantId) {
        return db.count("select count(*)" + FROM + " and not (" + ON_HAND + " > s.min_qty)",
                SqlValues.of("tenantId", tenantId));
    }

    public long countRows(UUID tenantId, UUID branchId, String search, LowStockView view) {
        return db.count("select count(*)" + FROM + filters(branchId, search) + viewFilter(view),
                scope(tenantId, branchId, search));
    }

    /** Emptiest first (out, then by how far under), then by name; ties by id so pages never overlap. */
    public List<LowRow> rows(UUID tenantId, UUID branchId, String search, LowStockView view, int offset, int limit) {
        SqlValues p = scope(tenantId, branchId, search).and("offset", offset)
                .and("limit", limit);
        return db.list("select s.item_id, m.code, m.name, s.branch_id, br.name as branch_name, " + ON_HAND
                + " as on_hand, s.min_qty, s.max_qty, s.reorder_qty" + FROM + filters(branchId, search)
                + viewFilter(view) + " order by case when " + OUT + " then 0 else 1 end, lower(m.name), "
                + "lower(br.name), s.id offset :offset limit :limit", p,
                row -> new LowRow(row.uuid("item_id"), row.text("code"),
                        row.text("name"), row.uuid("branch_id"), row.text("branch_name"),
                        row.decimal("on_hand"), row.decimal("min_qty"), row.decimal("max_qty"),
                        row.decimal("reorder_qty")));
    }

    /** Unexpired stock and the reorder level per medicine at a branch; a medicine with either is listed. */
    public Map<UUID, ReorderFacts.ItemStock> stockAndLevels(UUID tenantId, UUID branchId, LocalDate today) {
        Map<UUID, ReorderFacts.ItemStock> out = new HashMap<>();
        db.list("""
                select coalesce(oh.item_id, s.item_id) as item_id, coalesce(oh.qty, 0) as on_hand,
                       s.min_qty, s.max_qty, s.reorder_qty
                  from (select b.item_id, sum(sb.qty) as qty
                          from stock_balance sb
                          join batch b on b.tenant_id = sb.tenant_id and b.id = sb.batch_id
                         where sb.tenant_id = :tenantId and sb.branch_id = :branchId and b.expiry_date >= :today
                         group by b.item_id) oh
                  full join (select item_id, min_qty, max_qty, reorder_qty from item_branch_setting
                              where tenant_id = :tenantId and branch_id = :branchId) s on s.item_id = oh.item_id""", SqlValues.of("tenantId", tenantId).and("branchId", branchId).and("today", today),
                row -> out.put(row.uuid("item_id"), new ReorderFacts.ItemStock(row.decimal("on_hand"), row.decimal("min_qty"),
                        row.decimal("max_qty"), row.decimal("reorder_qty"))));
        return out;
    }

    private static String viewFilter(LowStockView view) {
        return switch (view) {
            case ALL -> "";
            case OUT -> " and " + OUT;
            case LOW -> " and not (" + ON_HAND + " > s.min_qty)";
        };
    }

    private static String filters(UUID branchId, String search) {
        return (branchId == null ? "" : " and s.branch_id = :branchId")
                + (search == null ? "" : " and (lower(m.name) like :pattern escape '!' or lower(m.code) like :pattern escape '!')");
    }

    private static SqlValues scope(UUID tenantId, UUID branchId, String search) {
        SqlValues p = SqlValues.of("tenantId", tenantId);
        if (branchId != null) {
            p.and("branchId", branchId);
        }
        if (search != null) {
            p.and("pattern", SearchText.contains(search));
        }
        return p;
    }
}
