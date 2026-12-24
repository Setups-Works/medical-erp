package com.setupsworks.marunthagam.modules.sales.service;

import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesGroupRegister;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesGroupRegister} over sales and sales-return lines, under the RLS tenant. */
@Service
@Transactional(readOnly = true)
class SalesGroupRegisterService implements SalesGroupRegister {

    private static final String LINES = """
            with x (item_id, current, qty, amount, costed, cost) as (
                select l.item_id, i.doc_date >= :from, l.qty + l.free_qty, l.taxable,
                       case when coalesce(b.landed_cost, b.purchase_rate) is null then 0 else l.taxable end,
                       coalesce(round((l.qty + l.free_qty) * coalesce(b.landed_cost, b.purchase_rate), 4), 0)
                  from sales_line l
                  join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                  left join batch b on b.id = l.batch_id and b.tenant_id = l.tenant_id
                 where l.tenant_id = :t and i.status = 'POSTED' and i.doc_date between :previousFrom and :to
                   and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                union all
                select l.item_id, r.return_date >= :from, -l.qty, -l.taxable, 0, 0
                  from sales_return_line l
                  join sales_return r on r.id = l.return_id and r.tenant_id = l.tenant_id
                 where l.tenant_id = :t and r.status = 'POSTED' and r.return_date between :previousFrom and :to
                   and (cast(:branchId as uuid) is null or r.branch_id = :branchId)
            )
            """;

    private final NamedParameterJdbcTemplate jdbc;

    SalesGroupRegisterService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Fixed SQL chosen by the enum, never by caller text. */
    private record Group(String join, String key, String name) {
    }

    private static Group group(Grouping by) {
        return switch (by) {
            case GROUP -> new Group("left join item_category g on g.id = m.therapeutic_class_id and g.tenant_id = :t",
                    "coalesce(g.id::text, '')", "coalesce(min(g.name), '')");
            case CATEGORY -> new Group("left join item_category g on g.id = m.category_id and g.tenant_id = :t",
                    "coalesce(g.id::text, '')", "coalesce(min(g.name), '')");
            case BRAND -> new Group("", "coalesce(lower(btrim(m.brand)), '')", "coalesce(min(btrim(m.brand)), '')");
            case MANUFACTURER -> new Group("left join manufacturer g on g.id = m.manufacturer_id and g.tenant_id = :t",
                    "coalesce(g.id::text, '')", "coalesce(min(g.name), '')");
        };
    }

    @Override
    public List<Row> rows(UUID tenantId, Grouping by, UUID branchId, LocalDate from, LocalDate to, int offset,
            int limit) {
        Group g = group(by);
        return jdbc.query(LINES + "select " + g.key() + " as k, " + g.name() + " as name, "
                + "coalesce(sum(x.qty) filter (where x.current), 0) as qty, "
                + "coalesce(sum(x.amount) filter (where x.current), 0) as amount, "
                + "coalesce(sum(x.costed) filter (where x.current), 0) as costed, "
                + "coalesce(sum(x.cost) filter (where x.current), 0) as cost, "
                + "coalesce(sum(x.amount) filter (where not x.current), 0) as previous "
                + "from x join item m on m.id = x.item_id and m.tenant_id = :t " + g.join()
                + " group by 1 order by 4 desc, 2, 1 offset :offset limit :limit",
                params(tenantId, branchId, from, to).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Row(rs.getString("k"), rs.getString("name"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("amount"), rs.getBigDecimal("costed"), rs.getBigDecimal("cost"),
                        rs.getBigDecimal("previous")));
    }

    @Override
    public long count(UUID tenantId, Grouping by, UUID branchId, LocalDate from, LocalDate to) {
        Group g = group(by);
        Long n = jdbc.queryForObject(LINES + "select count(distinct " + g.key() + ") from x join item m on m.id = x.item_id "
                + "and m.tenant_id = :t " + g.join(), params(tenantId, branchId, from, to), Long.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return new MapSqlParameterSource("t", tenantId)
                .addValue("branchId", branchId, Types.OTHER)
                .addValue("from", Date.valueOf(from), Types.DATE)
                .addValue("to", Date.valueOf(to), Types.DATE)
                .addValue("previousFrom", Date.valueOf(from.minusDays(days)), Types.DATE);
    }
}
