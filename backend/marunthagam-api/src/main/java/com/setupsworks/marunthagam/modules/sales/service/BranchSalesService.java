package com.setupsworks.marunthagam.modules.sales.service;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.BranchSales;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link BranchSales} over {@code sales_invoice} and {@code sales_line}, under the RLS tenant. */
@Service
class BranchSalesService implements BranchSales {

    private final NamedParameterJdbcTemplate jdbc;

    BranchSalesService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Bill> posted(UUID tenantId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                select i.id, i.branch_id, i.grand_total, i.taxable_total,
                       (select count(*) from sales_line l where l.tenant_id = i.tenant_id and l.invoice_id = i.id) as lines
                  from sales_invoice i
                 where i.tenant_id = :tenantId and i.status = 'POSTED' and i.doc_date between :from and :to
                """, new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to)),
                (rs, n) -> new Bill(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getBigDecimal("grand_total"), rs.getBigDecimal("taxable_total"), rs.getInt("lines")));
    }
}
