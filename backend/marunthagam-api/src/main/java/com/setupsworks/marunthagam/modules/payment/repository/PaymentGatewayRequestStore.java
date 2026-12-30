package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Payments asked for at the counter through the business's own provider (POS-08). */
@Repository
public class PaymentGatewayRequestStore {

    public record Request(UUID id, UUID branchId, BigDecimal amount, String kind, String linkId, String url, String status,
            String paymentId, Instant paidAt) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PaymentGatewayRequestStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** False when this key was already used. */
    public boolean start(UUID tenantId, UUID id, UUID branchId, String key, BigDecimal amount, UUID by, Instant now) {
        return jdbc.update("""
                insert into payment_gateway_request (id, tenant_id, branch_id, idempotency_key, amount, status, created_at,
                    created_by, updated_at, updated_by)
                values (:id, :tenant, :branch, :key, :amount, 'STARTING', :now, :by, :now, :by)
                on conflict (tenant_id, idempotency_key) do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenant", tenantId).addValue("branch", branchId)
                        .addValue("key", key).addValue("amount", amount).addValue("now", Timestamp.from(now))
                        .addValue("by", by)) == 1;
    }

    public Optional<Request> byKey(UUID tenantId, String key) {
        return jdbc.query("select * from payment_gateway_request where tenant_id = :t and idempotency_key = :k",
                new MapSqlParameterSource("t", tenantId).addValue("k", key), PaymentGatewayRequestStore::row)
                .stream().findFirst();
    }

    public Optional<Request> find(UUID tenantId, UUID id) {
        return jdbc.query("select * from payment_gateway_request where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id), PaymentGatewayRequestStore::row)
                .stream().findFirst();
    }

    /** Moves an unfinished request on; one that is already finished never changes. False when nothing changed. */
    public boolean move(UUID tenantId, UUID id, String status, String kind, String linkId, String url, String paymentId, Instant paidAt,
            UUID by, Instant now) {
        return jdbc.update("""
                update payment_gateway_request set status = :status, kind = coalesce(:kind, kind), provider_link_id = coalesce(:link, provider_link_id),
                    url = coalesce(:url, url), provider_payment_id = :payment, paid_at = :paidAt, updated_at = :now,
                    updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and status in ('STARTING', 'WAITING') and status <> :status""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("status", status)
                        .addValue("kind", kind, Types.VARCHAR).addValue("link", linkId, Types.VARCHAR).addValue("url", url, Types.VARCHAR)
                        .addValue("payment", paymentId, Types.VARCHAR)
                        .addValue("paidAt", paidAt == null ? null : Timestamp.from(paidAt), Types.TIMESTAMP)
                        .addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }

    private static Request row(ResultSet rs, int n) throws SQLException {
        Timestamp paid = rs.getTimestamp("paid_at");
        return new Request(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getBigDecimal("amount"), rs.getString("kind"), rs.getString("provider_link_id"), rs.getString("url"),
                rs.getString("status"), rs.getString("provider_payment_id"), paid == null ? null : paid.toInstant());
    }
}
