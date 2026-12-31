package com.setupsworks.marunthagam.modules.sales.service;

import java.sql.Date;
import java.sql.Types;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesProfit;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesProfit} over posted sales lines and their batches, under the RLS tenant. */
@Service
@Transactional(readOnly = true)
class SalesProfitService implements SalesProfit {

    private static final String FROM = """
              from sales_line l
              join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
              join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
              left join item_category g on g.id = m.category_id and g.tenant_id = m.tenant_id
              left join batch b on b.id = l.batch_id and b.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and i.status = 'POSTED'
               and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)""";

    private static final String COST = "coalesce(b.landed_cost, b.purchase_rate)";

    private final NamedParameterJdbcTemplate jdbc;

    SalesProfitService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Fixed SQL chosen by the enum, never by caller text. */
    private record Group(String key, String label, String date, String order) {
    }

    private static Group group(Grouping by) {
        return switch (by) {
            case BILL -> new Group("i.id::text", "min(i.doc_no)", "min(i.doc_date)", "3 desc, 2 desc, 1");
            case ITEM -> new Group("m.id::text", "min(m.name)", "null::date", "5 desc, 2, 1");
            case CATEGORY -> new Group("coalesce(g.id::text, '')", "coalesce(min(g.name), '')", "null::date",
                    "5 desc, 2, 1");
        };
    }

    @Override
    public List<Row> rows(UUID tenantId, Grouping by, Filter filter, int offset, int limit) {
        Group g = group(by);
        return jdbc.query("select " + g.key() + " as k, " + g.label() + " as label, " + g.date() + " as d,"
                + " sum(l.qty + l.free_qty) as qty, sum(l.taxable) as taxable,"
                + " coalesce(sum(l.taxable) filter (where " + COST + " is not null), 0) as costed,"
                + " coalesce(sum(round((l.qty + l.free_qty) * " + COST + ", 4)), 0) as cost,"
                + " count(*) filter (where " + COST + " is null) as uncosted\n" + FROM
                + "\n group by 1 order by " + g.order() + " offset :offset limit :limit",
                params(tenantId, filter).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> {
                    Date d = rs.getDate("d");
                    return new Row(rs.getString("k"), rs.getString("label"), d == null ? null : d.toLocalDate(),
                            rs.getBigDecimal("qty"), rs.getBigDecimal("taxable"), rs.getBigDecimal("costed"),
                            rs.getBigDecimal("cost"), rs.getLong("uncosted"));
                });
    }

    @Override
    public long count(UUID tenantId, Grouping by, Filter filter) {
        Long n = jdbc.queryForObject("select count(distinct " + group(by).key() + ") " + FROM,
                params(tenantId, filter), Long.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource params(UUID tenantId, Filter f) {
        return new MapSqlParameterSource("tenantId", tenantId)
                .addValue("branchId", f.branchId(), Types.OTHER)
                .addValue("from", f.from() == null ? null : Date.valueOf(f.from()), Types.DATE)
                .addValue("to", f.to() == null ? null : Date.valueOf(f.to()), Types.DATE);
    }
}
