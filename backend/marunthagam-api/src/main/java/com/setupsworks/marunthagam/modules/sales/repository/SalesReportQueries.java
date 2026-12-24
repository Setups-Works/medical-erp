package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesHistory.ItemFilter;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory.ItemSalesRow;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read models for the sales reports: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. Posted invoices only. */
@Repository
public class SalesReportQueries {

    private static final String ITEM_FROM = """
              from sales_line l
              join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
              join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and i.status = 'POSTED'
               and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)
               and (cast(:pattern as text) is null or lower(m.name) like :pattern escape '\\'
                    or lower(m.code) like :pattern escape '\\')""";

    private final NamedParameterJdbcTemplate jdbc;

    SalesReportQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long itemSalesCount(UUID tenantId, ItemFilter f) {
        Long n = jdbc.queryForObject("select count(distinct l.item_id) " + ITEM_FROM, params(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    /** Biggest taxable value first, then name; ties by id so pages never overlap. */
    public List<ItemSalesRow> itemSales(UUID tenantId, ItemFilter f, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select m.id, m.code, m.name, sum(l.qty) as qty, sum(l.free_qty) as free_qty,
                       count(distinct l.invoice_id) as invoices, sum(l.taxable) as taxable,
                       sum(l.line_total) as total
                """ + ITEM_FROM + """

                 group by m.id, m.code, m.name
                 order by sum(l.taxable) desc, lower(m.name), m.id offset :offset limit :limit""", p,
                (rs, n) -> new ItemSalesRow(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getLong("invoices"),
                        rs.getBigDecimal("taxable"), rs.getBigDecimal("total")));
    }

    private static MapSqlParameterSource params(UUID tenantId, ItemFilter f) {
        return new MapSqlParameterSource("tenantId", tenantId)
                .addValue("branchId", f.branchId(), java.sql.Types.OTHER)
                .addValue("from", f.from() == null ? null : Date.valueOf(f.from()), java.sql.Types.DATE)
                .addValue("to", f.to() == null ? null : Date.valueOf(f.to()), java.sql.Types.DATE)
                .addValue("pattern", f.q() == null ? null : "%" + f.q().toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                        .replace("%", "\\%").replace("_", "\\_") + "%", java.sql.Types.VARCHAR);
    }
}
