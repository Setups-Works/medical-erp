package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** ABC ranking and stock flow (ANX-02) from the ledger. Read-only; every statement names the tenant. */
@Repository
public class FastMovingStore {

    public record Row(int rank, UUID itemId, String itemCode, String itemName, BigDecimal soldQty, BigDecimal soldValue, BigDecimal share, BigDecimal cumulativeShare, String abc,
            BigDecimal opening, BigDecimal in, BigDecimal out, BigDecimal closing) {
    }

    public record Filter(Collection<UUID> branches, String like, String abc) {
    }

    public record Flow(BigDecimal openingValue, BigDecimal inValue, BigDecimal outValue, BigDecimal closingValue) {
    }

    public record ClassTotal(String abc, long items, BigDecimal value) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    FastMovingStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Per medicine over the chosen branches: flow in quantity and value, and what was sold (sales less sales returns). */
    private static final String FLOW = """
            with mv as (
                select b.item_id, m.qty_change, m.movement_type, m.occurred_at, coalesce(b.landed_cost, 0) as cost
                  from inventory_movement m join batch b on b.id = m.batch_id and b.tenant_id = m.tenant_id
                 where m.tenant_id = :t and m.branch_id in (:branches) and m.occurred_at < :to),
            flow as (
                select item_id,
                       coalesce(sum(qty_change) filter (where occurred_at < :from), 0) as opening,
                       coalesce(sum(qty_change) filter (where occurred_at >= :from and qty_change > 0), 0) as qin,
                       coalesce(-sum(qty_change) filter (where occurred_at >= :from and qty_change < 0), 0) as qout,
                       coalesce(sum(qty_change), 0) as closing,
                       coalesce(sum(qty_change * cost) filter (where occurred_at < :from), 0) as opening_value,
                       coalesce(sum(qty_change * cost) filter (where occurred_at >= :from and qty_change > 0), 0) as in_value,
                       coalesce(-sum(qty_change * cost) filter (where occurred_at >= :from and qty_change < 0), 0) as out_value,
                       coalesce(sum(qty_change * cost), 0) as closing_value,
                       coalesce(-sum(qty_change) filter (where occurred_at >= :from and movement_type in ('SALE', 'SALES_RETURN')), 0) as sold_qty,
                       coalesce(-sum(qty_change * cost) filter (where occurred_at >= :from and movement_type in ('SALE', 'SALES_RETURN')), 0) as sold_value
                  from mv group by item_id),
            ranked as (
                select f.*, i.code as item_code, i.name as item_name,
                       case when :byVolume then f.sold_qty else f.sold_value end as measure
                  from flow f join item i on i.id = f.item_id and i.tenant_id = :t),
            scored as (
                select r.*, row_number() over (order by r.measure desc, r.item_name, r.item_id) as rnk,
                       sum(r.measure) over () as total,
                       sum(r.measure) over (order by r.measure desc, r.item_name, r.item_id rows between unbounded preceding and current row) as cum
                  from ranked r where r.measure > 0),
            classed as (
                select s.*, (s.cum - s.measure) * 100 / s.total as before_pct,
                       case when (s.cum - s.measure) * 100 / s.total < :aPct then 'A' when (s.cum - s.measure) * 100 / s.total < :bPct then 'B' else 'C' end as abc
                  from scored s)
            """;

    private static MapSqlParameterSource params(UUID tenantId, Instant from, Instant to, boolean byVolume, int aPct, int bPct, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("from", Timestamp.from(from)).addValue("to", Timestamp.from(to)).addValue("byVolume", byVolume)
                .addValue("aPct", aPct).addValue("bPct", bPct).addValue("branches", f.branches().isEmpty() ? List.of(new UUID(0, 0)) : f.branches());
        if (f.like() != null) {
            p.addValue("like", f.like());
        }
        if (f.abc() != null) {
            p.addValue("abc", f.abc());
        }
        return p;
    }

    private static String where(Filter f) {
        StringBuilder w = new StringBuilder(" where true");
        if (f.like() != null) {
            w.append(" and (lower(item_name) like :like escape '\\' or lower(coalesce(item_code, '')) like :like escape '\\')");
        }
        if (f.abc() != null) {
            w.append(" and abc = :abc");
        }
        return w.toString();
    }

    public long count(UUID tenantId, Instant from, Instant to, boolean byVolume, int aPct, int bPct, Filter f) {
        Long n = jdbc.queryForObject(FLOW + "select count(*) from classed" + where(f), params(tenantId, from, to, byVolume, aPct, bPct, f), Long.class);
        return n == null ? 0 : n;
    }

    public List<Row> page(UUID tenantId, Instant from, Instant to, boolean byVolume, int aPct, int bPct, Filter f, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, from, to, byVolume, aPct, bPct, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(FLOW + "select *, measure * 100 / total as share_pct, cum * 100 / total as cum_pct from classed" + where(f) + " order by rnk offset :offset limit :limit", p,
                (rs, n) -> new Row(rs.getInt("rnk"), rs.getObject("item_id", UUID.class), rs.getString("item_code"), rs.getString("item_name"), rs.getBigDecimal("sold_qty"), rs.getBigDecimal("sold_value"),
                        rs.getBigDecimal("share_pct"), rs.getBigDecimal("cum_pct"), rs.getString("abc"), rs.getBigDecimal("opening"), rs.getBigDecimal("qin"), rs.getBigDecimal("qout"),
                        rs.getBigDecimal("closing")));
    }

    /** Items and sold value per class over the search (the class filter is ignored so the totals stay whole). */
    public List<ClassTotal> classTotals(UUID tenantId, Instant from, Instant to, boolean byVolume, int aPct, int bPct, Filter f) {
        Filter noClass = new Filter(f.branches(), f.like(), null);
        return jdbc.query(FLOW + "select abc, count(*), coalesce(sum(measure), 0) from classed" + where(noClass) + " group by abc", params(tenantId, from, to, byVolume, aPct, bPct, noClass),
                (rs, n) -> new ClassTotal(rs.getString(1), rs.getLong(2), rs.getBigDecimal(3)));
    }

    /** The stock-flow card: value of opening, receipts, issues and closing over every medicine with movements (not only the ranked ones). */
    public Flow flow(UUID tenantId, Instant from, Instant to, Filter f) {
        Filter noClass = new Filter(f.branches(), null, null);
        return jdbc.queryForObject(FLOW + "select coalesce(sum(opening_value), 0), coalesce(sum(in_value), 0), coalesce(sum(out_value), 0), coalesce(sum(closing_value), 0) from flow",
                params(tenantId, from, to, false, 0, 0, noClass), (rs, n) -> new Flow(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4)));
    }
}
