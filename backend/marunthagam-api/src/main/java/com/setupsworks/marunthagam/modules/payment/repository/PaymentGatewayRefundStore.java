package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Money sent back to customers through the business's own provider (POS-08). */
@Repository
public class PaymentGatewayRefundStore {

    public record Refund(UUID id, UUID requestId, UUID creditNoteId, String creditNoteNo, BigDecimal amount, String reason,
            String status, String providerId, String failure, Instant createdAt) {

        public boolean live() {
            return !"FAILED".equals(status);
        }
    }

    private final NamedParameterJdbcTemplate jdbc;

    PaymentGatewayRefundStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void start(UUID tenantId, Refund r, String key, UUID by) {
        jdbc.update("""
                insert into payment_gateway_refund (id, tenant_id, request_id, credit_note_id, credit_note_no, idempotency_key,
                    amount, reason, status, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :request, :note, :noteNo, :key, :amount, :reason, 'STARTING', :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", r.id()).addValue("t", tenantId).addValue("request", r.requestId())
                        .addValue("note", r.creditNoteId(), Types.OTHER).addValue("noteNo", r.creditNoteNo(), Types.VARCHAR)
                        .addValue("key", key).addValue("amount", r.amount()).addValue("reason", r.reason())
                        .addValue("now", Timestamp.from(r.createdAt())).addValue("by", by));
    }

    public Optional<Refund> byKey(UUID tenantId, String key) {
        return one("idempotency_key = :v", tenantId, key, false);
    }

    public Optional<Refund> byProvider(UUID tenantId, String providerId) {
        return one("provider_refund_id = :v", tenantId, providerId, false);
    }

    public Optional<Refund> find(UUID tenantId, UUID id, boolean lock) {
        return one("id = :v", tenantId, id, lock);
    }

    private Optional<Refund> one(String where, UUID tenantId, Object value, boolean lock) {
        return jdbc.query("select * from payment_gateway_refund where tenant_id = :t and " + where + (lock ? " for update" : ""),
                new MapSqlParameterSource("t", tenantId).addValue("v", value), PaymentGatewayRefundStore::row).stream().findFirst();
    }

    /** Every refund of these requests, oldest first. */
    public Map<UUID, List<Refund>> of(UUID tenantId, Collection<UUID> requestIds) {
        Map<UUID, List<Refund>> out = new HashMap<>();
        if (!requestIds.isEmpty()) {
            jdbc.query("select * from payment_gateway_refund where tenant_id = :t and request_id in (:ids) order by created_at, id",
                    new MapSqlParameterSource("t", tenantId).addValue("ids", requestIds), PaymentGatewayRefundStore::row)
                    .forEach(r -> out.computeIfAbsent(r.requestId(), k -> new java.util.ArrayList<>()).add(r));
        }
        return out;
    }

    /** What has been, or may still be, paid out online for a credit note. */
    public BigDecimal paidOut(UUID tenantId, UUID creditNoteId) {
        return jdbc.queryForObject("""
                select coalesce(sum(amount), 0) from payment_gateway_refund
                 where tenant_id = :t and credit_note_id = :n and status <> 'FAILED'""",
                new MapSqlParameterSource("t", tenantId).addValue("n", creditNoteId), BigDecimal.class);
    }

    /** {@code by} is null when Razorpay told us. */
    public void move(UUID tenantId, UUID id, String status, String providerId, String failure, UUID by, Instant now) {
        jdbc.update("""
                update payment_gateway_refund set status = :status, provider_refund_id = coalesce(:provider, provider_refund_id),
                    failure = :failure, updated_at = :now, updated_by = coalesce(:by, updated_by), version = version + 1
                 where tenant_id = :t and id = :id""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("status", status)
                        .addValue("provider", providerId, Types.VARCHAR).addValue("failure", failure, Types.VARCHAR)
                        .addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER));
    }

    private static Refund row(ResultSet rs, int n) throws SQLException {
        return new Refund(rs.getObject("id", UUID.class), rs.getObject("request_id", UUID.class),
                rs.getObject("credit_note_id", UUID.class), rs.getString("credit_note_no"), rs.getBigDecimal("amount"),
                rs.getString("reason"), rs.getString("status"), rs.getString("provider_refund_id"), rs.getString("failure"),
                rs.getTimestamp("created_at").toInstant());
    }
}
