package com.setupsworks.marunthagam.modules.sales.service;

import java.sql.Date;
import java.sql.Types;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesExceptions;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesExceptions} over the billing tables, under the RLS tenant. */
@Service
@Transactional(readOnly = true)
class SalesExceptionsService implements SalesExceptions {

    /** One row per exception: kind, when, who, branch, document, detail, amount. */
    private static final String ALL = """
            with e (kind, at, user_id, branch_id, doc_no, detail, amount) as (
                select 'CANCELLED', i.cancelled_at, i.updated_by, i.branch_id, i.doc_no::text, i.cancel_reason::text, i.grand_total
                  from sales_invoice i where i.tenant_id = :t and i.status = 'CANCELLED'
                union all
                select 'BACK_DATED', i.posted_at, i.created_by, i.branch_id, i.doc_no::text,
                       'Dated ' || to_char(i.doc_date, 'DD-MM-YYYY'), i.grand_total
                  from sales_invoice i
                 where i.tenant_id = :t and i.status = 'POSTED' and i.doc_date < (i.posted_at at time zone 'Asia/Kolkata')::date
                union all
                select 'REPRINTED', p.printed_at, p.printed_by, p.branch_id, i.doc_no::text, 'Copy ' || p.copy_no, i.grand_total
                  from sales_print_log p join sales_invoice i on i.id = p.invoice_id and i.tenant_id = p.tenant_id
                 where p.tenant_id = :t and p.copy_no > 1
                union all
                select 'BELOW_COST', i.posted_at, i.created_by, i.branch_id, i.doc_no::text,
                       string_agg(l.item_name, ', ' order by l.line_no),
                       sum(round((l.qty + l.free_qty) * coalesce(b.landed_cost, b.purchase_rate), 4) - l.taxable)
                  from sales_line l
                  join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                  join batch b on b.id = l.batch_id and b.tenant_id = l.tenant_id
                 where l.tenant_id = :t and i.status = 'POSTED'
                   and l.taxable < round((l.qty + l.free_qty) * coalesce(b.landed_cost, b.purchase_rate), 4)
                 group by i.id, i.posted_at, i.created_by, i.branch_id, i.doc_no
                union all
                select 'DISCOUNT_APPROVED', i.posted_at, i.created_by, i.branch_id, i.doc_no::text, a.summary::text, i.grand_total
                  from approval_request a
                  join sales_invoice i on i.idempotency_key = a.entity_id and i.tenant_id = a.tenant_id
                 where a.tenant_id = :t and a.approval_type = 'DISCOUNT' and a.status = 'APPROVED' and i.status = 'POSTED'
                union all
                select 'FEFO_OVERRIDE', i.posted_at, i.created_by, i.branch_id, i.doc_no::text,
                       l.item_name || ': ' || l.fefo_override_reason, l.line_total
                  from sales_line l join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :t and i.status = 'POSTED' and l.fefo_override_reason is not null
                union all
                select 'DRAFT_DISCARDED', h.discarded_at, h.discarded_by, h.branch_id, h.label::text, h.customer_name::text, null::numeric
                  from held_bill h where h.tenant_id = :t and h.status = 'DISCARDED'
                union all
                select 'NO_STOCK', r.refused_at, r.refused_by, r.branch_id, null::text, r.message::text, null::numeric
                  from sales_refused_bill r where r.tenant_id = :t
            )
            """;

    private static final String WHERE = """
             where (cast(:kind as text) is null or e.kind = :kind)
               and (cast(:branchId as uuid) is null or e.branch_id = :branchId)
               and (cast(:from as date) is null or (e.at at time zone 'Asia/Kolkata')::date >= :from)
               and (cast(:to as date) is null or (e.at at time zone 'Asia/Kolkata')::date <= :to)
            """;

    private static final String BY_DAY = "select (e.at at time zone 'Asia/Kolkata')::date as day, u.full_name, e.kind, "
            + "count(*) as n from e left join app_user u on u.id = e.user_id and u.tenant_id = :t " + WHERE
            + " group by 1, 2, 3";

    private final NamedParameterJdbcTemplate jdbc;

    SalesExceptionsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Row> rows(UUID tenantId, Filter filter, int offset, int limit) {
        return jdbc.query(ALL + "select e.kind, e.at, u.full_name, b.name as branch_name, e.doc_no, e.detail, e.amount "
                + "from e left join app_user u on u.id = e.user_id and u.tenant_id = :t "
                + "left join branch b on b.id = e.branch_id and b.tenant_id = :t " + WHERE
                + " order by e.at desc, e.kind, e.doc_no offset :offset limit :limit",
                params(tenantId, filter).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Row(Kind.valueOf(rs.getString("kind")), rs.getTimestamp("at").toInstant(),
                        rs.getString("full_name"), rs.getString("branch_name"), rs.getString("doc_no"),
                        rs.getString("detail"), rs.getBigDecimal("amount")));
    }

    @Override
    public long count(UUID tenantId, Filter filter) {
        return scalar(ALL + "select count(*) from e " + WHERE, params(tenantId, filter));
    }

    @Override
    public List<DayCount> byUserAndDay(UUID tenantId, Filter filter, int offset, int limit) {
        return jdbc.query(ALL + BY_DAY + " order by 1 desc, 4 desc, 2, 3 offset :offset limit :limit",
                params(tenantId, filter).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new DayCount(rs.getDate("day").toLocalDate(), rs.getString("full_name"),
                        Kind.valueOf(rs.getString("kind")), rs.getLong("n")));
    }

    @Override
    public long byUserAndDayCount(UUID tenantId, Filter filter) {
        return scalar(ALL + "select count(*) from (" + BY_DAY + ") x", params(tenantId, filter));
    }

    private long scalar(String sql, MapSqlParameterSource p) {
        Long n = jdbc.queryForObject(sql, p, Long.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource params(UUID tenantId, Filter f) {
        return new MapSqlParameterSource("t", tenantId)
                .addValue("kind", f.kind() == null ? null : f.kind().name(), Types.VARCHAR)
                .addValue("branchId", f.branchId(), Types.OTHER)
                .addValue("from", f.from() == null ? null : Date.valueOf(f.from()), Types.DATE)
                .addValue("to", f.to() == null ? null : Date.valueOf(f.to()), Types.DATE);
    }
}
