package com.setupsworks.meno.modules.sales.service;

import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.modules.sales.api.StaffPerformance;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link StaffPerformance}: plain JDBC under RLS; every statement names the tenant; the SQL is chosen by the enum, never by caller text. */
@Service
@Transactional(readOnly = true)
class StaffPerformanceService implements StaffPerformance {

    private final NamedParameterJdbcTemplate jdbc;

    StaffPerformanceService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Row> rows(UUID tenantId, By by, UUID branchId, LocalDate from, LocalDate to) {
        String invoiceKey = switch (by) {
            case USER -> "i.created_by";
            case SALESMAN -> "css.salesman_id";
            case BRANCH -> "i.branch_id";
        };
        String returnKey = switch (by) {
            case USER -> "r.created_by";
            case SALESMAN -> "rcs.salesman_id";
            case BRANCH -> "r.branch_id";
        };
        String name = switch (by) {
            case USER -> "left join app_user n on n.id = y.k and n.tenant_id = :t";
            case SALESMAN -> "left join salesman n on n.id = y.k and n.tenant_id = :t";
            case BRANCH -> "left join branch n on n.id = y.k and n.tenant_id = :t";
        };
        String label = by == By.USER ? "n.full_name" : "n.name";
        String invoiceJoin = by == By.SALESMAN ? "left join customer_sales_setup css on css.party_id = i.party_id and css.tenant_id = i.tenant_id" : "";
        String returnJoin = by == By.SALESMAN ? "left join customer_sales_setup rcs on rcs.party_id = r.party_id and rcs.tenant_id = r.tenant_id" : "";
        String sql = """
                with x (k, kind, gross, total, discount, taxable) as (
                    select %1$s, 'S', i.gross_total, i.grand_total, i.discount_total + i.bill_discount_total, i.taxable_total
                      from sales_invoice i %3$s
                     where i.tenant_id = :t and i.status = 'POSTED' and i.doc_date between :from and :to and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                    union all
                    select %1$s, 'C', 0, i.grand_total, 0, 0
                      from sales_invoice i %3$s
                     where i.tenant_id = :t and i.status = 'CANCELLED' and (i.cancelled_at at time zone 'Asia/Kolkata')::date between :from and :to and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                    union all
                    select %2$s, 'R', 0, r.grand_total, 0, r.taxable_total
                      from sales_return r %4$s
                     where r.tenant_id = :t and r.status = 'POSTED' and r.return_date between :from and :to and (cast(:branchId as uuid) is null or r.branch_id = :branchId)
                ), y as (
                    select k, count(*) filter (where kind = 'S') as bills, coalesce(sum(gross) filter (where kind = 'S'), 0) as gross, coalesce(sum(total) filter (where kind = 'S'), 0) as sales,
                           coalesce(sum(discount) filter (where kind = 'S'), 0) as discount, count(*) filter (where kind = 'R') as returns, coalesce(sum(total) filter (where kind = 'R'), 0) as returned,
                           count(*) filter (where kind = 'C') as cancelled, coalesce(sum(total) filter (where kind = 'C'), 0) as cancelled_value, coalesce(sum(taxable) filter (where kind = 'S'), 0) as taxable, coalesce(sum(taxable) filter (where kind = 'R'), 0) as returned_taxable
                      from x group by k
                )
                select coalesce(y.k::text, '') as key, coalesce(%5$s, '') as name, y.bills, y.gross, y.sales, y.discount, y.returns, y.returned, y.cancelled, y.cancelled_value, y.taxable, y.returned_taxable
                  from y %6$s order by y.sales desc, 2, 1""".formatted(invoiceKey, returnKey, invoiceJoin, returnJoin, label, name);
        return jdbc.query(sql, new MapSqlParameterSource("t", tenantId).addValue("branchId", branchId, Types.OTHER).addValue("from", Date.valueOf(from), Types.DATE).addValue("to", Date.valueOf(to), Types.DATE),
                (rs, n) -> new Row(rs.getString("key"), rs.getString("name"), rs.getLong("bills"), rs.getBigDecimal("gross"), rs.getBigDecimal("sales"), rs.getBigDecimal("discount"), rs.getLong("returns"), rs.getBigDecimal("returned"),
                        rs.getLong("cancelled"), rs.getBigDecimal("cancelled_value"), rs.getBigDecimal("taxable"), rs.getBigDecimal("returned_taxable")));
    }
}
