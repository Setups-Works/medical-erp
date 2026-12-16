package com.setupsworks.meno.modules.purchase.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.modules.purchase.api.PurchaseLedgerSource.LedgerInvoice;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Posted invoices of one supplier for the supplier ledger. Plain JDBC, bound parameters, tenant filter plus RLS. */
@Repository
public class PurchaseLedgerQueries {

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseLedgerQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<LedgerInvoice> postedInvoices(UUID tenantId, UUID supplierId) {
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name, i.grand_total
                  from purchase_invoice i
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.party_id = :supplierId and i.status = 'POSTED'
                 order by i.doc_date, i.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("supplierId", supplierId),
                (rs, n) -> new LedgerInvoice(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getBigDecimal("grand_total")));
    }
}
