package com.setupsworks.marunthagam.modules.sales.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource.LedgerInvoice;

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

    /** One query for many customers; the rows are grouped by customer, oldest first. */
    public java.util.Map<UUID, List<LedgerInvoice>> postedInvoicesOf(UUID tenantId, java.util.Collection<UUID> customerIds) {
        java.util.Map<UUID, List<LedgerInvoice>> byCustomer = new java.util.LinkedHashMap<>();
        if (customerIds.isEmpty()) {
            return byCustomer;
        }
        jdbc.query("""
                select i.party_id, i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name, i.grand_total - coalesce((select sum(p.amount) from sales_payment p
                           where p.tenant_id = i.tenant_id and p.invoice_id = i.id and p.tender <> 'CREDIT'), 0) as owed
                  from sales_invoice i
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.party_id in (:ids) and i.status = 'POSTED'
                   -- a counter bill paid in full is not owed (POS-07); one without payment rows is owed whole
                   and i.grand_total > coalesce((select sum(p.amount) from sales_payment p
                           where p.tenant_id = i.tenant_id and p.invoice_id = i.id and p.tender <> 'CREDIT'), 0)
                 order by i.doc_date, i.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", customerIds),
                rs -> {
                    byCustomer.computeIfAbsent(rs.getObject("party_id", UUID.class), k -> new java.util.ArrayList<>())
                            .add(new LedgerInvoice(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                                    rs.getObject("doc_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                                    rs.getString("branch_name"), rs.getBigDecimal("owed")));
                });
        return byCustomer;
    }

    public List<LedgerInvoice> postedInvoices(UUID tenantId, UUID customerId) {
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name, i.grand_total - coalesce((select sum(p.amount) from sales_payment p
                           where p.tenant_id = i.tenant_id and p.invoice_id = i.id and p.tender <> 'CREDIT'), 0) as owed
                  from sales_invoice i
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.party_id = :customerId and i.status = 'POSTED'
                   -- a counter bill paid in full is not owed (POS-07); one without payment rows is owed whole
                   and i.grand_total > coalesce((select sum(p.amount) from sales_payment p
                           where p.tenant_id = i.tenant_id and p.invoice_id = i.id and p.tender <> 'CREDIT'), 0)
                 order by i.doc_date, i.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("customerId", customerId),
                (rs, n) -> new LedgerInvoice(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getBigDecimal("owed")));
    }
}
