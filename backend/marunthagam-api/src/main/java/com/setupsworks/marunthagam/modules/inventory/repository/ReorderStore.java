package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.inventory.domain.LowStockView;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Reorder levels ({@code item_branch_setting}) and the Low stock list, plain JDBC with bound parameters only. On hand
 * is the sum of {@code stock_balance.qty} over the medicine's batches in that branch (0 with no batches). The state
 * tests ({@link #OUT}, {@link #LOW}) repeat {@code ReorderRules.state} because the list filters, counts and pages in SQL.
 */
@Repository
public class ReorderStore {

    public record Level(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            BigDecimal minQty, BigDecimal maxQty, BigDecimal reorderQty, Instant updatedAt, long version) {
    }

    public record LevelValues(BigDecimal minQty, BigDecimal maxQty, BigDecimal reorderQty) {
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

    private final NamedParameterJdbcTemplate jdbc;

    ReorderStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ levels

    private static final String LEVEL_SELECT = "select s.id, s.item_id, m.code, m.name, s.branch_id, br.name as branch_name, "
            + "s.min_qty, s.max_qty, s.reorder_qty, s.updated_at, s.version";

    private static Level level(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Level(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("code"),
                rs.getString("name"), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                rs.getBigDecimal("min_qty"), rs.getBigDecimal("max_qty"), rs.getBigDecimal("reorder_qty"),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    public Page<Level> levels(UUID tenantId, UUID branchId, String search, int offset, int limit) {
        MapSqlParameterSource p = scope(tenantId, branchId, search);
        String where = filters(branchId, search);
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, p, Long.class);
        List<Level> rows = jdbc.query(LEVEL_SELECT + FROM + where
                + " order by lower(m.name), lower(br.name), s.id offset :offset limit :limit",
                p.addValue("offset", offset).addValue("limit", limit), (rs, n) -> level(rs));
        return new Page<>(rows, total == null ? 0 : total);
    }

    /** One level, optionally locked for the update / delete that follows. */
    public Optional<Level> find(UUID tenantId, UUID branchId, UUID itemId, boolean lock) {
        // FOR UPDATE cannot lock the joined side that is nullable, so lock the setting row only.
        return jdbc.query(LEVEL_SELECT + """
                  from item_branch_setting s
                  join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
                  join branch br on br.tenant_id = s.tenant_id and br.id = s.branch_id
                 where s.tenant_id = :tenantId and s.branch_id = :branchId and s.item_id = :itemId"""
                + (lock ? " for update of s" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("itemId", itemId),
                (rs, n) -> level(rs)).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID branchId, UUID itemId, LevelValues v, UUID userId, Instant now) {
        jdbc.update("""
                insert into item_branch_setting (id, tenant_id, branch_id, item_id, min_qty, max_qty, reorder_qty,
                                                 created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :itemId, :min, :max, :reorder, :now, :userId, :now, :userId)""",
                values(tenantId, branchId, itemId, v, userId, now).addValue("id", Uuids.v7()));
    }

    public void update(UUID tenantId, UUID branchId, UUID itemId, LevelValues v, UUID userId, Instant now) {
        jdbc.update("""
                update item_branch_setting set min_qty = :min, max_qty = :max, reorder_qty = :reorder,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and branch_id = :branchId and item_id = :itemId""",
                values(tenantId, branchId, itemId, v, userId, now));
    }

    public void delete(UUID tenantId, UUID branchId, UUID itemId) {
        jdbc.update("delete from item_branch_setting where tenant_id = :tenantId and branch_id = :branchId "
                + "and item_id = :itemId", new MapSqlParameterSource("tenantId", tenantId)
                        .addValue("branchId", branchId).addValue("itemId", itemId));
    }

    private static MapSqlParameterSource values(UUID tenantId, UUID branchId, UUID itemId, LevelValues v, UUID userId,
            Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                .addValue("itemId", itemId).addValue("min", v.minQty()).addValue("max", v.maxQty())
                .addValue("reorder", v.reorderQty()).addValue("now", Timestamp.from(now))
                .addValue("userId", userId);
    }

    // ------------------------------------------------------------------ low stock

    /** Low, out and total levels over the filter (not the view), so every tab can show its count. */
    public Counts counts(UUID tenantId, UUID branchId, String search) {
        return jdbc.queryForObject("select count(*) filter (where " + LOW + ") as low, count(*) filter (where " + OUT
                + ") as out, count(*) as set_count" + FROM + filters(branchId, search),
                scope(tenantId, branchId, search),
                (rs, n) -> new Counts(rs.getLong("low"), rs.getLong("out"), rs.getLong("set_count")));
    }

    /** Medicines below their level in the whole tenant (the Inventory dashboard tile): low plus out. */
    public long needingReorder(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*)" + FROM + " and not (" + ON_HAND + " > s.min_qty)",
                new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    public long countRows(UUID tenantId, UUID branchId, String search, LowStockView view) {
        Long n = jdbc.queryForObject("select count(*)" + FROM + filters(branchId, search) + viewFilter(view),
                scope(tenantId, branchId, search), Long.class);
        return n == null ? 0 : n;
    }

    /** Emptiest first (out, then by how far under), then by name; ties by id so pages never overlap. */
    public List<LowRow> rows(UUID tenantId, UUID branchId, String search, LowStockView view, int offset, int limit) {
        MapSqlParameterSource p = scope(tenantId, branchId, search).addValue("offset", offset)
                .addValue("limit", limit);
        return jdbc.query("select s.item_id, m.code, m.name, s.branch_id, br.name as branch_name, " + ON_HAND
                + " as on_hand, s.min_qty, s.max_qty, s.reorder_qty" + FROM + filters(branchId, search)
                + viewFilter(view) + " order by case when " + OUT + " then 0 else 1 end, lower(m.name), "
                + "lower(br.name), s.id offset :offset limit :limit", p,
                (rs, n) -> new LowRow(rs.getObject("item_id", UUID.class), rs.getString("code"),
                        rs.getString("name"), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                        rs.getBigDecimal("on_hand"), rs.getBigDecimal("min_qty"), rs.getBigDecimal("max_qty"),
                        rs.getBigDecimal("reorder_qty")));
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
                + (search == null ? "" : " and (lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern escape '\\')");
    }

    private static MapSqlParameterSource scope(UUID tenantId, UUID branchId, String search) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        if (branchId != null) {
            p.addValue("branchId", branchId);
        }
        if (search != null) {
            p.addValue("pattern", "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        return p;
    }
}
