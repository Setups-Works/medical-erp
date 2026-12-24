package com.setupsworks.marunthagam.modules.sales.service;

import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.ManufacturerSales;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ManufacturerSales}: plain JDBC under RLS; every statement names the tenant. */
@Service
@Transactional(readOnly = true)
class ManufacturerSalesService implements ManufacturerSales {

    private final NamedParameterJdbcTemplate jdbc;

    ManufacturerSalesService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Row> rows(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                with x (item_id, invoice_id, sold_qty, sold_amount, ret_qty, ret_amount) as (
                    select l.item_id, i.id, l.qty + l.free_qty, l.taxable, 0, 0
                      from sales_line l join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                     where l.tenant_id = :t and i.status = 'POSTED' and i.doc_date between :from and :to and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                    union all
                    select l.item_id, null, 0, 0, l.qty, l.taxable
                      from sales_return_line l join sales_return r on r.id = l.return_id and r.tenant_id = l.tenant_id
                     where l.tenant_id = :t and r.status = 'POSTED' and r.return_date between :from and :to and (cast(:branchId as uuid) is null or r.branch_id = :branchId)
                )
                select coalesce(g.id::text, '') as k, coalesce(min(g.name), '') as name, count(distinct x.invoice_id) as bills,
                       coalesce(sum(x.sold_qty), 0) as sold_qty, coalesce(sum(x.sold_amount), 0) as sold_amount, coalesce(sum(x.ret_qty), 0) as ret_qty, coalesce(sum(x.ret_amount), 0) as ret_amount
                  from x join item m on m.id = x.item_id and m.tenant_id = :t
                  left join manufacturer g on g.id = m.manufacturer_id and g.tenant_id = m.tenant_id
                 group by 1 order by 5 desc, 2, 1""",
                new MapSqlParameterSource("t", tenantId).addValue("branchId", branchId, Types.OTHER).addValue("from", Date.valueOf(from), Types.DATE).addValue("to", Date.valueOf(to), Types.DATE),
                (rs, n) -> new Row(rs.getString("k"), rs.getString("name"), rs.getLong("bills"), rs.getBigDecimal("sold_qty"), rs.getBigDecimal("sold_amount"), rs.getBigDecimal("ret_qty"), rs.getBigDecimal("ret_amount")));
    }
}
