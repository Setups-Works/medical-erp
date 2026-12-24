package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read side of the Expiry dashboard (INV-05): batches that still have stock, by expiry date. Plain JDBC, every value a
 * bound parameter, only fixed clause text is joined. The window arrives as an expiry-date range computed from
 * configuration; no threshold is written here. Valued like the stock overview ({@link StockStore#VALUE}).
 */
@Repository
public class ExpiryStore {

    /** Which batches: expired (expiry before today) or expiring from today up to and including {@code lastDay}. */
    public record Range(boolean expired, LocalDate today, LocalDate lastDay) {
    }

    public record Row(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo, UUID branchId,
            String branchName, LocalDate expiryDate, BigDecimal qty, BigDecimal mrp, BigDecimal landedCost,
            BigDecimal purchaseRate, String status) {
    }

    /** Count, quantity and value of one set of batches. */
    public record Figures(long batchCount, BigDecimal qty, BigDecimal value) {
    }

    /** The expired batches and the batches expiring within each requested number of days (same order as asked). */
    public record Summary(Figures expired, List<Figures> windows) {
    }

    private static final String JOINS = " " + """
              from batch b
              join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
              join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
              left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id""";

    private static final String WHERE = " where b.tenant_id = :tenantId and " + StockStore.BATCHES_WITH_STOCK;

    private static final String FROM = JOINS + WHERE;

    /**
     * The supplier of a batch (RPT-05, for returns), builder's rule, Prakalya to confirm: only when every inbound
     * movement that says where the batch came from (PURCHASE, OPENING, TRANSFER_IN) is a purchase invoice of ONE
     * supplier. A batch with opening stock, a transfer in, a purchase with no invoice link, or invoices of several
     * suppliers has no single supplier (null), so stock is never returned to the wrong party. Other inbound
     * movements (sales return, count, adjustment) say nothing about origin and are ignored. Nothing writes
     * PURCHASE movements yet, so until purchase posting does (source_type PURCHASE_INVOICE) every batch is "no
     * single supplier".
     */
    static final String PURCHASE_INVOICE_SOURCE = "PURCHASE_INVOICE";

    private static final String SUPPLIER_JOIN = " " + """
              left join lateral (
                    select case when count(*) > 0
                                 and count(*) filter (where mv.movement_type <> 'PURCHASE' or pi.party_id is null) = 0
                                 and count(distinct pi.party_id) = 1
                                then (array_agg(pi.party_id))[1] end as party_id
                      from inventory_movement mv
                      left join purchase_invoice pi on mv.source_type = :purchaseSource
                           and pi.tenant_id = mv.tenant_id and pi.id = mv.source_id
                     where mv.tenant_id = b.tenant_id and mv.batch_id = b.id and mv.qty_change > 0
                       and mv.movement_type in ('PURCHASE', 'OPENING', 'TRANSFER_IN')) sup on true
              left join party sp on sp.tenant_id = b.tenant_id and sp.id = sup.party_id""";

    /** One supplier (or none) with the expiring batches attributed to it. {@code value} is null when no cost is known. */
    public record SupplierRow(UUID supplierId, String supplierName, long batchCount, BigDecimal qty,
            BigDecimal value) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ExpiryStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(UUID tenantId, Range range, UUID branchId, String search) {
        Long n = jdbc.queryForObject("select count(*)" + FROM + filters(range, branchId, search),
                params(tenantId, range, branchId, search), Long.class);
        return n == null ? 0 : n;
    }

    /** Earliest expiry first (the stock to deal with first); ties by medicine, batch and id so pages never overlap. */
    public List<Row> page(UUID tenantId, Range range, UUID branchId, String search, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, range, branchId, search).addValue("offset", offset)
                .addValue("limit", limit);
        return jdbc.query("""
                select b.id, b.item_id, m.code, m.name, b.batch_no, b.branch_id, br.name as branch_name,
                       b.expiry_date, coalesce(s.qty, 0) as qty, b.mrp, b.landed_cost, b.purchase_rate, b.status"""
                + FROM + filters(range, branchId, search)
                + " order by b.expiry_date, lower(m.name), lower(b.batch_no), b.id offset :offset limit :limit", p,
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("code"), rs.getString("name"), rs.getString("batch_no"),
                        rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                        rs.getObject("expiry_date", LocalDate.class), rs.getBigDecimal("qty"), rs.getBigDecimal("mrp"),
                        rs.getBigDecimal("landed_cost"), rs.getBigDecimal("purchase_rate"), rs.getString("status")));
    }

    public long supplierCount(UUID tenantId, Range range, UUID branchId) {
        Long n = jdbc.queryForObject("select count(*) from (select 1 " + JOINS + SUPPLIER_JOIN + WHERE
                + filters(range, branchId, null) + " group by sup.party_id) g",
                supplierParams(tenantId, range, branchId), Long.class);
        return n == null ? 0 : n;
    }

    /** By supplier name, the batches with no single supplier last; ties by id so pages never overlap. */
    public List<SupplierRow> suppliers(UUID tenantId, Range range, UUID branchId, int offset, int limit) {
        MapSqlParameterSource p = supplierParams(tenantId, range, branchId).addValue("offset", offset)
                .addValue("limit", limit);
        return jdbc.query("select sup.party_id, min(sp.name) as supplier_name, count(*) as n, "
                + "coalesce(sum(coalesce(s.qty, 0)), 0) as q, case when bool_or(coalesce(b.landed_cost, "
                + "b.purchase_rate) is not null) then sum(" + StockStore.VALUE + ") end as v "
                + JOINS + SUPPLIER_JOIN + WHERE + filters(range, branchId, null) + " group by sup.party_id "
                + "order by lower(min(sp.name)) nulls last, sup.party_id nulls last offset :offset limit :limit", p,
                (rs, n) -> new SupplierRow(rs.getObject("party_id", UUID.class), rs.getString("supplier_name"),
                        rs.getLong("n"), rs.getBigDecimal("q"), rs.getBigDecimal("v")));
    }

    private static MapSqlParameterSource supplierParams(UUID tenantId, Range range, UUID branchId) {
        return params(tenantId, range, branchId, null).addValue("purchaseSource", PURCHASE_INVOICE_SOURCE);
    }

    /** One pass over the filtered batches: the expired ones and, cumulatively, those expiring within each window. */
    public Summary summary(UUID tenantId, UUID branchId, String search, LocalDate today, List<Integer> windowDays) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("today", today);
        StringBuilder select = new StringBuilder("select ").append(aggregate("b.expiry_date < :today"));
        for (int i = 0; i < windowDays.size(); i++) {
            p.addValue("last" + i, today.plusDays(windowDays.get(i)));
            select.append(", ").append(aggregate("b.expiry_date >= :today and b.expiry_date <= :last" + i, "w" + i));
        }
        String filters = (branchId == null ? "" : " and b.branch_id = :branchId") + searchClause(search);
        if (branchId != null) {
            p.addValue("branchId", branchId);
        }
        if (search != null) {
            p.addValue("pattern", pattern(search));
        }
        return jdbc.queryForObject(select + FROM + filters, p, (rs, n) -> {
            Figures expired = figures(rs, "x");
            List<Figures> windows = new java.util.ArrayList<>();
            for (int i = 0; i < windowDays.size(); i++) {
                windows.add(figures(rs, "w" + i));
            }
            return new Summary(expired, windows);
        });
    }

    private static String aggregate(String condition) {
        return aggregate(condition, "x");
    }

    private static String aggregate(String condition, String alias) {
        return "count(*) filter (where " + condition + ") as " + alias + "_n, coalesce(sum(coalesce(s.qty, 0)) filter (where "
                + condition + "), 0) as " + alias + "_q, coalesce(sum(" + StockStore.VALUE + ") filter (where "
                + condition + "), 0) as " + alias + "_v";
    }

    private static Figures figures(java.sql.ResultSet rs, String alias) throws java.sql.SQLException {
        return new Figures(rs.getLong(alias + "_n"), rs.getBigDecimal(alias + "_q"), rs.getBigDecimal(alias + "_v"));
    }

    private static String filters(Range range, UUID branchId, String search) {
        String when = range.expired() ? " and b.expiry_date < :today"
                : " and b.expiry_date >= :today and b.expiry_date <= :lastDay";
        return when + (branchId == null ? "" : " and b.branch_id = :branchId") + searchClause(search);
    }

    private static String searchClause(String search) {
        return search == null ? "" : " and (lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern "
                + "escape '\\' or lower(b.batch_no) like :pattern escape '\\')";
    }

    private static MapSqlParameterSource params(UUID tenantId, Range range, UUID branchId, String search) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("today", range.today());
        if (!range.expired()) {
            p.addValue("lastDay", range.lastDay());
        }
        if (branchId != null) {
            p.addValue("branchId", branchId);
        }
        if (search != null) {
            p.addValue("pattern", pattern(search));
        }
        return p;
    }

    private static String pattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
