package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesDiscountHistory.DiscountFilter;
import com.setupsworks.marunthagam.modules.sales.api.SalesDiscountHistory.ItemDiscountRow;
import com.setupsworks.marunthagam.modules.sales.api.SalesDiscountHistory.UserDiscountRow;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read models for the discount report: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. Posted invoices, discounted rows only. */
@Repository
public class SalesDiscountQueries {

    private static final String ITEM_BASE = """
              from sales_line l
              join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
              join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and i.status = 'POSTED' and l.discount > 0
               and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)
               and (cast(:pattern as text) is null or lower(m.name) like :pattern escape '\\'
                    or lower(m.code) like :pattern escape '\\')""";

    private static final String USER_BASE = """
              from sales_invoice i
              left join app_user u on u.id = i.created_by and u.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.status = 'POSTED' and i.discount_total > 0
               and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)
               and (cast(:pattern as text) is null or lower(u.full_name) like :pattern escape '\\')""";

    private final NamedParameterJdbcTemplate jdbc;

    SalesDiscountQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long byItemCount(UUID tenantId, DiscountFilter f) {
        Long n = jdbc.queryForObject("select count(distinct l.item_id) " + ITEM_BASE, params(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    /** Biggest discount first, then name; ties by id so pages never overlap. */
    public List<ItemDiscountRow> byItem(UUID tenantId, DiscountFilter f, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select m.id, m.code, m.name, count(*) as lines, count(distinct l.invoice_id) as invoices,
                       sum(l.qty * l.rate) as gross, sum(l.discount) as discount
                """ + ITEM_BASE + """

                 group by m.id, m.code, m.name
                 order by sum(l.discount) desc, lower(m.name), m.id offset :offset limit :limit""", p,
                (rs, n) -> new ItemDiscountRow(rs.getObject("id", UUID.class), rs.getString("code"),
                        rs.getString("name"), rs.getLong("lines"), rs.getLong("invoices"),
                        rs.getBigDecimal("gross"), rs.getBigDecimal("discount")));
    }

    public long byUserCount(UUID tenantId, DiscountFilter f) {
        Long n = jdbc.queryForObject("select count(*) from (select 1 " + USER_BASE + " group by i.created_by) g",
                params(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    /** Biggest discount first; bills with no recorded user form one row, last among equals. */
    public List<UserDiscountRow> byUser(UUID tenantId, DiscountFilter f, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select i.created_by as user_id, max(u.full_name) as user_name, count(*) as invoices,
                       sum(i.gross_total) as gross, sum(i.discount_total) as discount
                """ + USER_BASE + """

                 group by i.created_by
                 order by sum(i.discount_total) desc, lower(max(u.full_name)) nulls last, i.created_by nulls last
                 offset :offset limit :limit""", p,
                (rs, n) -> new UserDiscountRow(rs.getObject("user_id", UUID.class), rs.getString("user_name"),
                        rs.getLong("invoices"), rs.getBigDecimal("gross"), rs.getBigDecimal("discount")));
    }

    private static MapSqlParameterSource params(UUID tenantId, DiscountFilter f) {
        return new MapSqlParameterSource("tenantId", tenantId)
                .addValue("branchId", f.branchId(), java.sql.Types.OTHER)
                .addValue("from", f.from() == null ? null : Date.valueOf(f.from()), java.sql.Types.DATE)
                .addValue("to", f.to() == null ? null : Date.valueOf(f.to()), java.sql.Types.DATE)
                .addValue("pattern", f.q() == null ? null : "%" + f.q().toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                        .replace("%", "\\%").replace("_", "\\_") + "%", java.sql.Types.VARCHAR);
    }
}
