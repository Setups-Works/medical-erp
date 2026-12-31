package com.setupsworks.marunthagam.modules.sales.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesInvoiceLookup;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesInvoiceLookup} over {@code sales_invoice}, filtered on the tenant as well as by RLS. */
@Service
class SalesInvoiceLookupService implements SalesInvoiceLookup {

    private final NamedParameterJdbcTemplate jdbc;

    SalesInvoiceLookupService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<InvoiceRef> find(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select id, branch_id, doc_no, status from sales_invoice where tenant_id = :tenant and id = :id",
                new MapSqlParameterSource("tenant", tenantId).addValue("id", invoiceId),
                (rs, n) -> new InvoiceRef(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("doc_no"), rs.getString("status"))).stream().findFirst();
    }
}
