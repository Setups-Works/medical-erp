package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesBookSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class SalesBookSourceService implements SalesBookSource {

    private final NamedParameterJdbcTemplate jdbc;

    SalesBookSourceService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Sale> find(UUID tenantId, UUID invoiceId) {
        var p = new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId);
        List<Paid> paid = jdbc.query("""
                select tender, amount, reference from sales_payment where tenant_id = :tenantId and invoice_id = :id
                 order by line_no""", p, (rs, n) -> new Paid(rs.getString("tender"), rs.getBigDecimal("amount"), rs.getString("reference")));
        return jdbc.query("""
                select id, branch_id, doc_no, doc_date, party_id, customer_name, payment_mode_label, grand_total,
                       taxable_total, cgst_total, sgst_total, igst_total, cess_total, tcs_amount, tds_amount, charges_total
                  from sales_invoice where tenant_id = :tenantId and id = :id and status = 'POSTED'""", p,
                (rs, n) -> new Sale(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("doc_no"), rs.getObject("doc_date", java.time.LocalDate.class),
                        rs.getObject("party_id", UUID.class), rs.getString("customer_name"),
                        rs.getString("payment_mode_label"), rs.getBigDecimal("grand_total"),
                        rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"),
                        rs.getBigDecimal("sgst_total"), rs.getBigDecimal("igst_total"),
                        rs.getBigDecimal("cess_total"), rs.getBigDecimal("tcs_amount"),
                        rs.getBigDecimal("tds_amount"), paid, rs.getBigDecimal("charges_total"))).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> postedWithUpiReference(UUID tenantId, String reference) {
        return jdbc.queryForList("""
                select i.id from sales_payment p join sales_invoice i on i.id = p.invoice_id and i.tenant_id = p.tenant_id
                 where p.tenant_id = :tenantId and p.tender = 'UPI' and p.reference = :reference and i.status = 'POSTED'
                 order by i.posted_at, i.id limit 1""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("reference", reference), UUID.class).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> postedIds(UUID tenantId) {
        return jdbc.queryForList("""
                select id from sales_invoice where tenant_id = :tenantId and status = 'POSTED'
                 order by doc_date, id""", new MapSqlParameterSource("tenantId", tenantId), UUID.class);
    }
}
