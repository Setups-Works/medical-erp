package com.setupsworks.meno.modules.sales.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.modules.sales.api.SalesLedgerSource.LedgerInvoice;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Posted invoices of one customer for the customer ledger. Plain JDBC, bound parameters, tenant filter plus RLS. */
@Repository
public class SalesLedgerQueries {

    private final NamedParameterJdbcTemplate jdbc;

    SalesLedgerQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<LedgerInvoice> postedInvoices(UUID tenantId, UUID customerId) {
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name, i.grand_total
                  from sales_invoice i
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.party_id = :customerId and i.status = 'POSTED'
                 order by i.doc_date, i.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("customerId", customerId),
                (rs, n) -> new LedgerInvoice(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getBigDecimal("grand_total")));
    }
}
