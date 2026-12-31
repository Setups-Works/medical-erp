package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Dead / slow-moving stock (INV-13): stock per branch and medicine against the sales in the ledger. Read-only; every statement names the tenant. */
@Repository
public class NonMovingStore {

    public record Row(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, BigDecimal onHand, BigDecimal value, Instant heldSince,
            LocalDate nearestExpiry, Instant lastSale, BigDecimal soldInWindow, String classification) {
    }

    public record Filter(Collection<UUID> branches, String like, String classification) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    NonMovingStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Rows that are dead (no sale since {@code deadFrom} and the stock was already there then) or slow (it would last longer than
     * {@code coverDays} at the rate of the sales since {@code windowFrom}, {@code windowDays} long), worst value first.
     */
    private static final String CTE = """
            with stock as (
                select b.branch_id, b.item_id, sum(s.qty) as qty, sum(s.qty * coalesce(b.landed_cost, 0)) as value, min(b.created_at) as held_since, min(b.expiry_date) as nearest
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :t and s.qty > 0 and b.status <> 'RECALLED' group by b.branch_id, b.item_id),
            sales as (
                select m.branch_id, b.item_id,
                       max(m.occurred_at) filter (where m.movement_type = 'SALE') as last_sale,
                       coalesce(-sum(m.qty_change) filter (where m.occurred_at >= :windowFrom), 0) as sold
                  from inventory_movement m join batch b on b.id = m.batch_id and b.tenant_id = m.tenant_id
                 where m.tenant_id = :t and m.movement_type in ('SALE', 'SALES_RETURN') group by m.branch_id, b.item_id),
            classed as (
                select st.branch_id, br.name as branch_name, st.item_id, i.code as item_code, i.name as item_name, st.qty, st.value, st.held_since, st.nearest,
                       sa.last_sale, coalesce(sa.sold, 0) as sold,
                       case when st.held_since < :deadFrom and (sa.last_sale is null or sa.last_sale < :deadFrom) then 'DEAD'
                            when coalesce(sa.sold, 0) > 0 and st.qty * :windowDays > :coverDays * sa.sold then 'SLOW'
                            when coalesce(sa.sold, 0) <= 0 and st.held_since < :windowFrom then 'SLOW' end as class
                  from stock st join branch br on br.id = st.branch_id and br.tenant_id = :t join item i on i.id = st.item_id and i.tenant_id = :t
                  left join sales sa on sa.branch_id = st.branch_id and sa.item_id = st.item_id)
            """;

    private static MapSqlParameterSource params(UUID tenantId, Instant deadFrom, Instant windowFrom, int windowDays, int coverDays, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("deadFrom", Timestamp.from(deadFrom)).addValue("windowFrom", Timestamp.from(windowFrom))
                .addValue("windowDays", windowDays).addValue("coverDays", coverDays);
        if (f.branches() != null) {
            p.addValue("branches", f.branches().isEmpty() ? List.of(new UUID(0, 0)) : f.branches());
        }
        if (f.like() != null) {
            p.addValue("like", f.like());
        }
        if (f.classification() != null) {
            p.addValue("class", f.classification());
        }
        return p;
    }

    private static String where(Filter f) {
        StringBuilder w = new StringBuilder(" where class is not null");
        if (f.branches() != null) {
            w.append(" and branch_id in (:branches)");
        }
        if (f.like() != null) {
            w.append(" and (lower(item_name) like :like escape '\\' or lower(coalesce(item_code, '')) like :like escape '\\')");
        }
        if (f.classification() != null) {
            w.append(" and class = :class");
        }
        return w.toString();
    }

    public long count(UUID tenantId, Instant deadFrom, Instant windowFrom, int windowDays, int coverDays, Filter f) {
        Long n = jdbc.queryForObject(CTE + "select count(*) from classed" + where(f), params(tenantId, deadFrom, windowFrom, windowDays, coverDays, f), Long.class);
        return n == null ? 0 : n;
    }

    public List<Row> page(UUID tenantId, Instant deadFrom, Instant windowFrom, int windowDays, int coverDays, Filter f, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, deadFrom, windowFrom, windowDays, coverDays, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(CTE + "select * from classed" + where(f) + " order by value desc, item_name, branch_name, item_id offset :offset limit :limit", p, (rs, n) -> {
            Timestamp last = rs.getTimestamp("last_sale");
            return new Row(rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getObject("item_id", UUID.class), rs.getString("item_code"), rs.getString("item_name"),
                    rs.getBigDecimal("qty"), rs.getBigDecimal("value"), rs.getTimestamp("held_since").toInstant(), rs.getDate("nearest").toLocalDate(), last == null ? null : last.toInstant(),
                    rs.getBigDecimal("sold"), rs.getString("class"));
        });
    }

    /** Count and value per class over the filter, ignoring the class itself (so the tabs can show their totals). */
    public List<Object[]> totals(UUID tenantId, Instant deadFrom, Instant windowFrom, int windowDays, int coverDays, Filter f) {
        Filter noClass = new Filter(f.branches(), f.like(), null);
        return jdbc.query(CTE + "select class, count(*), coalesce(sum(value), 0) from classed" + where(noClass) + " group by class",
                params(tenantId, deadFrom, windowFrom, windowDays, coverDays, noClass), (rs, n) -> new Object[] { rs.getString(1), rs.getLong(2), rs.getBigDecimal(3) });
    }

    /** Units and landed cost on the shelf per branch and medicine (recalled batches left out, as above). */
    public List<com.setupsworks.marunthagam.modules.inventory.api.IdleStock.OnShelf> onShelf(UUID tenantId, Collection<UUID> branches) {
        return jdbc.query("""
                select b.branch_id, b.item_id, sum(s.qty) as qty, sum(s.qty * coalesce(b.landed_cost, 0)) as value
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.branch_id in (:branches) and s.qty > 0 and b.status <> 'RECALLED' group by b.branch_id, b.item_id""",
                new MapSqlParameterSource("t", tenantId).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches),
                (rs, n) -> new com.setupsworks.marunthagam.modules.inventory.api.IdleStock.OnShelf(rs.getObject("branch_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("value")));
    }
}
