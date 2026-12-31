package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The stock and sales statement per company (WHS-17): for each medicine the stock at the start of the month, what came in
 * and went out by kind, and the stock at the end, all replayed from the insert-only ledger. Quantities only. A medicine
 * is listed when it had stock at the start or any movement in the month. "Free" is the free quantity on the sale lines
 * that left stock in the month; it is taken out of Sales so the two never overlap. Everything that is neither a purchase,
 * a sale nor a return (adjustments, counts, transfers, vouchers, opening stock) is one net column, so the closing always
 * equals the ledger. Plain JDBC, bound parameters only.
 */
@Repository
public class StockStatementStore {

    /** Quantities are signed ledger sums turned into magnitudes where the column says "out". */
    public record Row(UUID itemId, String itemCode, String itemName, UUID manufacturerId, String manufacturerName,
            BigDecimal opening, BigDecimal purchase, BigDecimal purchaseReturn, BigDecimal sales,
            BigDecimal salesReturn, BigDecimal free, BigDecimal other, BigDecimal closing) {
    }

    public record Totals(long itemCount, BigDecimal opening, BigDecimal purchase, BigDecimal purchaseReturn,
            BigDecimal sales, BigDecimal salesReturn, BigDecimal free, BigDecimal other, BigDecimal closing) {
    }

    public record Company(UUID id, String name, String email) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    StockStatementStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code %s} = the branch filter on movements, the branch filter on the free subquery. */
    private static final String STATEMENT = """
            with moved as (
                select b.item_id,
                       coalesce(sum(m.qty_change) filter (where m.occurred_at < :start), 0) as opening,
                       coalesce(sum(m.qty_change) filter (where m.occurred_at >= :start and m.movement_type = 'PURCHASE'), 0) as purchase,
                       coalesce(-sum(m.qty_change) filter (where m.occurred_at >= :start and m.movement_type in ('PURCHASE_RETURN', 'EXPIRY_RETURN')), 0) as purchase_return,
                       coalesce(-sum(m.qty_change) filter (where m.occurred_at >= :start and m.movement_type = 'SALE'), 0) as sale_out,
                       coalesce(sum(m.qty_change) filter (where m.occurred_at >= :start and m.movement_type = 'SALES_RETURN'), 0) as sales_return,
                       coalesce(sum(m.qty_change) filter (where m.occurred_at >= :start and m.movement_type not in
                           ('PURCHASE', 'PURCHASE_RETURN', 'EXPIRY_RETURN', 'SALE', 'SALES_RETURN')), 0) as other,
                       sum(m.qty_change) as closing,
                       count(*) filter (where m.occurred_at >= :start) as in_month
                  from inventory_movement m
                  join batch b on b.tenant_id = m.tenant_id and b.id = m.batch_id and b.branch_id = m.branch_id
                 where m.tenant_id = :tenantId and m.occurred_at < :end%s
                 group by b.item_id),
            gifted as (
                select l.item_id, sum(l.free_qty) as free
                  from sales_line l
                 where l.tenant_id = :tenantId and l.id in (
                       select distinct m.source_line_id from inventory_movement m
                        where m.tenant_id = :tenantId and m.movement_type = 'SALE' and m.source_type = 'SALES_INVOICE'
                          and m.occurred_at >= :start and m.occurred_at < :end%s)
                 group by l.item_id),
            statement as (
                select i.id as item_id, i.code as item_code, i.name as item_name, mf.id as manufacturer_id,
                       mf.name as manufacturer_name, v.opening, v.purchase, v.purchase_return,
                       greatest(v.sale_out - coalesce(g.free, 0), 0) as sales, v.sales_return,
                       least(coalesce(g.free, 0), v.sale_out) as free, v.other, v.closing
                  from moved v
                  join item i on i.tenant_id = :tenantId and i.id = v.item_id
                  left join manufacturer mf on mf.tenant_id = i.tenant_id and mf.id = i.manufacturer_id
                  left join gifted g on g.item_id = v.item_id
                 where (v.opening <> 0 or v.in_month > 0)%s)
            """;

    private static String with(UUID branchId, UUID manufacturerId, String search) {
        String branch = branchId == null ? "" : " and m.branch_id = :branchId";
        String filters = (manufacturerId == null ? "" : " and i.manufacturer_id = :manufacturerId")
                + (search == null ? "" : " and (lower(i.name) like :like escape '\\' or lower(coalesce(i.code, '')) like :like escape '\\')");
        return STATEMENT.formatted(branch, branch, filters);
    }

    private static MapSqlParameterSource params(UUID tenantId, Instant start, Instant end, UUID branchId,
            UUID manufacturerId, String like) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("start", java.sql.Timestamp.from(start))
                .addValue("end", java.sql.Timestamp.from(end));
        if (branchId != null) {
            p.addValue("branchId", branchId);
        }
        if (manufacturerId != null) {
            p.addValue("manufacturerId", manufacturerId);
        }
        if (like != null) {
            p.addValue("like", like);
        }
        return p;
    }

    public Totals totals(UUID tenantId, Instant start, Instant end, UUID branchId, UUID manufacturerId, String like) {
        return jdbc.queryForObject(with(branchId, manufacturerId, like) + """
                select count(*) as n, coalesce(sum(opening), 0) as opening, coalesce(sum(purchase), 0) as purchase,
                       coalesce(sum(purchase_return), 0) as purchase_return, coalesce(sum(sales), 0) as sales,
                       coalesce(sum(sales_return), 0) as sales_return, coalesce(sum(free), 0) as free,
                       coalesce(sum(other), 0) as other, coalesce(sum(closing), 0) as closing
                  from statement""", params(tenantId, start, end, branchId, manufacturerId, like),
                (rs, i) -> new Totals(rs.getLong("n"), rs.getBigDecimal("opening"), rs.getBigDecimal("purchase"),
                        rs.getBigDecimal("purchase_return"), rs.getBigDecimal("sales"), rs.getBigDecimal("sales_return"),
                        rs.getBigDecimal("free"), rs.getBigDecimal("other"), rs.getBigDecimal("closing")));
    }

    /** Company by name (those without one last), then medicine by name. */
    public List<Row> page(UUID tenantId, Instant start, Instant end, UUID branchId, UUID manufacturerId, String like,
            int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, start, end, branchId, manufacturerId, like).addValue("offset", offset)
                .addValue("limit", limit);
        return jdbc.query(with(branchId, manufacturerId, like) + """
                select * from statement
                 order by (manufacturer_name is null), lower(manufacturer_name), lower(item_name), item_id
                 offset :offset limit :limit""", p,
                (rs, i) -> new Row(rs.getObject("item_id", UUID.class), rs.getString("item_code"), rs.getString("item_name"),
                        rs.getObject("manufacturer_id", UUID.class), rs.getString("manufacturer_name"),
                        rs.getBigDecimal("opening"), rs.getBigDecimal("purchase"), rs.getBigDecimal("purchase_return"),
                        rs.getBigDecimal("sales"), rs.getBigDecimal("sales_return"), rs.getBigDecimal("free"),
                        rs.getBigDecimal("other"), rs.getBigDecimal("closing")));
    }

    /** The company the statement is sent to; empty for an unknown id or another business's. */
    public Optional<Company> company(UUID tenantId, UUID manufacturerId) {
        return jdbc.query("select id, name, email from manufacturer where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", manufacturerId),
                (rs, i) -> new Company(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("email")))
                .stream().findFirst();
    }
}
