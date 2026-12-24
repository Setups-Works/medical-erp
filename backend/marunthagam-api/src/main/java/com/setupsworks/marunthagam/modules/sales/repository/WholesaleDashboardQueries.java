package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.WholesaleSalesFigures;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link WholesaleSalesFigures}: posted wholesale invoices only, under the caller's RLS tenant and filtering on tenant_id as well. */
@Repository
public class WholesaleDashboardQueries implements WholesaleSalesFigures {

    private static final String POSTED = " from sales_invoice where tenant_id = :tenantId and status = 'POSTED' "
            + "and sale_type = 'WHOLESALE' and doc_date between :from and :to";

    private final NamedParameterJdbcTemplate jdbc;

    WholesaleDashboardQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Totals totals(UUID tenantId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select count(*) as n, coalesce(sum(grand_total), 0) as total" + POSTED,
                range(tenantId, from, to), (rs, i) -> new Totals(rs.getLong("n"), rs.getBigDecimal("total")));
    }

    /**
     * Biggest buyers first. A customer with a party record is one row whatever name each invoice snapshotted (the
     * latest is shown); invoices without one are grouped by the typed name.
     */
    @Override
    public List<Customer> topCustomers(UUID tenantId, LocalDate from, LocalDate to, int limit) {
        return jdbc.query("""
                select party_id,
                       (array_agg(coalesce(customer_name, 'Unnamed customer') order by doc_date desc, id desc))[1] as name,
                       count(*) as n, sum(grand_total) as total
                """ + POSTED + """

                 group by party_id, case when party_id is null then customer_name end
                 order by sum(grand_total) desc, 2 limit :limit""",
                range(tenantId, from, to).addValue("limit", limit),
                (rs, i) -> new Customer(rs.getObject("party_id", UUID.class), rs.getString("name"), rs.getLong("n"),
                        rs.getBigDecimal("total")));
    }

    @Override
    public List<SalesmanSales> bySalesman(UUID tenantId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                select s.id as salesman_id, s.name, count(*) as n, sum(i.grand_total) as total
                  from sales_invoice i
                  left join customer_sales_setup c on c.tenant_id = i.tenant_id and c.party_id = i.party_id
                  left join salesman s on s.tenant_id = i.tenant_id and s.id = c.salesman_id
                 where i.tenant_id = :tenantId and i.status = 'POSTED' and i.sale_type = 'WHOLESALE'
                   and i.doc_date between :from and :to
                 group by s.id, s.name
                 order by sum(i.grand_total) desc, 2 nulls last""", range(tenantId, from, to),
                (rs, i) -> new SalesmanSales(rs.getObject("salesman_id", UUID.class), rs.getString("name"),
                        rs.getLong("n"), rs.getBigDecimal("total")));
    }

    private static MapSqlParameterSource range(UUID tenantId, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to));
    }
}
