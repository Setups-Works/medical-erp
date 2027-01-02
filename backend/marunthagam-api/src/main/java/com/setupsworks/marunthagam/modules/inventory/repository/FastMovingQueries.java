package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** ABC ranking and stock flow (ANX-02) from the ledger. Read-only; every statement names the tenant. */
@Repository
public class FastMovingQueries {

    public record Row(int rank, UUID itemId, String itemCode, String itemName, BigDecimal soldQty, BigDecimal soldValue, BigDecimal share, BigDecimal cumulativeShare, String abc,
            BigDecimal opening, BigDecimal in, BigDecimal out, BigDecimal closing) {
    }

    public record Filter(Collection<UUID> branches, String like, String abc) {
    }

    public record Flow(BigDecimal openingValue, BigDecimal inValue, BigDecimal outValue, BigDecimal closingValue) {
    }

    public record ClassTotal(String abc, long items, BigDecimal value) {
    }

    private final NativeSql db;

    FastMovingQueries(NativeSql db) {
        this.db = db;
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

    private static SqlValues params(UUID tenantId, Instant from, Instant to, boolean byVolume, int aPct, int bPct, Filter f) {
        SqlValues p = SqlValues.of("t", tenantId).and("from", from).and("to", to).and("byVolume", byVolume)
                .and("aPct", aPct).and("bPct", bPct).and("branches", f.branches().isEmpty() ? List.of(new UUID(0, 0)) : f.branches());
        if (f.like() != null) {
            p.and("like", f.like());
        }
        if (f.abc() != null) {
            p.and("abc", f.abc());
        }
        return p;
    }

    private static String where(Filter f) {
        StringBuilder w = new StringBuilder(" where true");
        if (f.like() != null) {
            w.append(" and (lower(item_name) like :like escape '!' or lower(coalesce(item_code, '')) like :like escape '!')");
        }
        if (f.abc() != null) {
            w.append(" and abc = :abc");
        }
        return w.toString();
    }

    public long count(UUID tenantId, Instant from, Instant to, boolean byVolume, int aPct, int bPct, Filter f) {
        return db.count(FLOW + "select count(*) from classed" + where(f), params(tenantId, from, to, byVolume, aPct, bPct, f));
    }

    public List<Row> page(UUID tenantId, Instant from, Instant to, boolean byVolume, int aPct, int bPct, Filter f, int offset, int limit) {
        SqlValues p = params(tenantId, from, to, byVolume, aPct, bPct, f).and("offset", offset).and("limit", limit);
        return db.list(FLOW + "select *, measure * 100 / total as share_pct, cum * 100 / total as cum_pct from classed" + where(f) + " order by rnk offset :offset limit :limit", p,
                row -> new Row(row.number("rnk"), row.uuid("item_id"), row.text("item_code"), row.text("item_name"), row.decimal("sold_qty"), row.decimal("sold_value"),
                        row.decimal("share_pct"), row.decimal("cum_pct"), row.text("abc"), row.decimal("opening"), row.decimal("qin"), row.decimal("qout"),
                        row.decimal("closing")));
    }

    /** Items and sold value per class over the search (the class filter is ignored so the totals stay whole). */
    public List<ClassTotal> classTotals(UUID tenantId, Instant from, Instant to, boolean byVolume, int aPct, int bPct, Filter f) {
        Filter noClass = new Filter(f.branches(), f.like(), null);
        return db.list(FLOW + "select abc, count(*) as n, coalesce(sum(measure), 0) as total from classed" + where(noClass) + " group by abc", params(tenantId, from, to, byVolume, aPct, bPct, noClass),
                row -> new ClassTotal(row.text(0), row.count(1), row.decimal(2)));
    }

    /** The stock-flow card: value of opening, receipts, issues and closing over every medicine with movements (not only the ranked ones). */
    public Flow flow(UUID tenantId, Instant from, Instant to, Filter f) {
        Filter noClass = new Filter(f.branches(), null, null);
        return db.one(FLOW + "select coalesce(sum(opening_value), 0) as opening, coalesce(sum(in_value), 0) as came_in, coalesce(sum(out_value), 0) as went_out, coalesce(sum(closing_value), 0) as closing from flow",
                params(tenantId, from, to, false, 0, 0, noClass), row -> new Flow(row.decimal(0), row.decimal(1), row.decimal(2), row.decimal(3)));
    }
}
