package com.setupsworks.marunthagam.modules.sales.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The e-invoice and e-way bill queues for the tenant health page (PLT-40): read only, always under one tenant.
 * "Queue" means waiting on the business, not on a background worker: an e-invoice not made yet, an e-way bill prepared
 * and not generated yet.
 */
@Repository
public class SalesHealthStore {

    /** @param label the document number and the customer, e.g. "WS/24-25/000012 · Sri Medicals" */
    public record Waiting(UUID id, String label, Instant since) {
    }

    private static final String PENDING_EINVOICES = """
            from sales_invoice i left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :t and i.status = 'POSTED' and i.sale_type = 'WHOLESALE' and i.einvoice_irn is null
               and not i.bill_of_supply and coalesce(i.customer_gstin, p.gstin) is not null""";

    private static final String PREPARED_EWAY = "from eway_bill b where b.tenant_id = :t and b.status = 'PREPARED'";

    private final NamedParameterJdbcTemplate jdbc;

    SalesHealthStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Posted wholesale invoices to a registered customer with no IRN yet (the "pending" state of /gst/e-invoices). */
    public long countPendingEInvoices(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) " + PENDING_EINVOICES, tenant(tenantId), Long.class);
        return n == null ? 0 : n;
    }

    /** Oldest first, by the time the invoice was posted. */
    public List<Waiting> pendingEInvoices(UUID tenantId, int limit) {
        return jdbc.query("select i.id, i.doc_no, coalesce(i.customer_name, p.name) as customer, i.posted_at "
                + PENDING_EINVOICES + " order by i.posted_at, i.id limit :limit", tenant(tenantId).addValue("limit", limit),
                (rs, n) -> new Waiting(rs.getObject("id", UUID.class), label(rs.getString("doc_no"), rs.getString("customer")),
                        rs.getTimestamp("posted_at").toInstant()));
    }

    public long countPreparedEwayBills(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) " + PREPARED_EWAY, tenant(tenantId), Long.class);
        return n == null ? 0 : n;
    }

    /** Oldest first, by the time the bill was prepared. */
    public List<Waiting> preparedEwayBills(UUID tenantId, int limit) {
        return jdbc.query("select b.id, b.doc_no, b.customer_name, b.created_at " + PREPARED_EWAY
                + " order by b.created_at, b.id limit :limit", tenant(tenantId).addValue("limit", limit),
                (rs, n) -> new Waiting(rs.getObject("id", UUID.class), label(rs.getString("doc_no"), rs.getString("customer_name")),
                        rs.getTimestamp("created_at").toInstant()));
    }

    private static String label(String docNo, String customer) {
        return customer == null || customer.isBlank() ? docNo : docNo + " · " + customer;
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }
}
