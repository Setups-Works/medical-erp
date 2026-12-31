package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource.InvoiceRef;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource.LedgerInvoice;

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

    public List<InvoiceRef> invoices(UUID tenantId, Collection<UUID> ids) {
        return jdbc.query("""
                select id, doc_no, doc_date, party_id, branch_id, status, grand_total
                  from purchase_invoice where tenant_id = :tenantId and id in (:ids)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids),
                (rs, n) -> new InvoiceRef(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getObject("party_id", UUID.class),
                        rs.getObject("branch_id", UUID.class), rs.getString("status"), rs.getBigDecimal("grand_total")));
    }
}
