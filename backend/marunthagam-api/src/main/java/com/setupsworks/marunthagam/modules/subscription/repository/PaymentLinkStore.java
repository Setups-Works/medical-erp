package com.setupsworks.marunthagam.modules.subscription.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Payment links for Marunthagam's invoices. */
@Repository
public class PaymentLinkStore {

    public record Link(UUID id, UUID invoiceId, UUID tenantId, String providerLinkId, String url, BigDecimal amount,
            String status) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PaymentLinkStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Link l, UUID by, Instant now) {
        jdbc.update("""
                insert into platform_payment_link (id, invoice_id, tenant_id, provider, provider_link_id, url, amount,
                    status, created_by, created_at)
                values (:id, :invoice, :tenant, 'RAZORPAY', :link, :url, :amount, :status, :by, :at)""",
                new MapSqlParameterSource("id", l.id()).addValue("invoice", l.invoiceId())
                        .addValue("tenant", l.tenantId()).addValue("link", l.providerLinkId()).addValue("url", l.url())
                        .addValue("amount", l.amount()).addValue("status", l.status()).addValue("by", by)
                        .addValue("at", Timestamp.from(now)));
    }

    /** The links still waiting for money, for one business. */
    public List<Link> openByTenant(UUID tenantId) {
        return jdbc.query("select * from platform_payment_link where tenant_id = :t and status = 'CREATED'",
                new MapSqlParameterSource("t", tenantId), PaymentLinkStore::row);
    }

    public Optional<Link> openByInvoice(UUID invoiceId) {
        return jdbc.query("select * from platform_payment_link where invoice_id = :i and status = 'CREATED'",
                new MapSqlParameterSource("i", invoiceId), PaymentLinkStore::row).stream().findFirst();
    }

    public Optional<Link> byProviderLink(String providerLinkId) {
        return jdbc.query("select * from platform_payment_link where provider = 'RAZORPAY' and provider_link_id = :l",
                new MapSqlParameterSource("l", providerLinkId), PaymentLinkStore::row).stream().findFirst();
    }

    /** Open links, the ones checked longest ago first. */
    public List<Link> openToCheck(int limit) {
        return jdbc.query("""
                select * from platform_payment_link where status = 'CREATED'
                 order by checked_at nulls first, created_at limit :n""",
                new MapSqlParameterSource("n", limit), PaymentLinkStore::row);
    }

    public void checked(UUID id, String status, Instant now) {
        jdbc.update("update platform_payment_link set status = :s, checked_at = :at where id = :id",
                new MapSqlParameterSource("id", id).addValue("s", status).addValue("at", Timestamp.from(now)));
    }

    private static Link row(ResultSet rs, int n) throws SQLException {
        return new Link(rs.getObject("id", UUID.class), rs.getObject("invoice_id", UUID.class),
                rs.getObject("tenant_id", UUID.class), rs.getString("provider_link_id"), rs.getString("url"),
                rs.getBigDecimal("amount"), rs.getString("status"));
    }
}
