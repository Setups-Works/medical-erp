package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Payments asked for at the counter through the business's own provider (POS-08). */
@Repository
public class PaymentGatewayRequestStore {

    public record Request(UUID id, UUID branchId, BigDecimal amount, String kind, String linkId, String url, String status,
            String paymentId, Instant paidAt, Instant createdAt, UUID invoiceId, String invoiceNo, BigDecimal billed) {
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

    public Optional<Request> byLink(UUID tenantId, String linkId) {
        return jdbc.query("select * from payment_gateway_request where tenant_id = :t and provider_link_id = :l",
                new MapSqlParameterSource("t", tenantId).addValue("l", linkId), PaymentGatewayRequestStore::row)
                .stream().findFirst();
    }

    /** The paid request with this provider payment id, locked until the transaction ends. */
    public Optional<Request> lockPaid(UUID tenantId, String paymentId) {
        return jdbc.query("select * from payment_gateway_request where tenant_id = :t and provider_payment_id = :p for update",
                new MapSqlParameterSource("t", tenantId).addValue("p", paymentId), PaymentGatewayRequestStore::row)
                .stream().findFirst();
    }

    public Optional<Request> lock(UUID tenantId, UUID id) {
        return jdbc.query("select * from payment_gateway_request where tenant_id = :t and id = :id for update",
                new MapSqlParameterSource("t", tenantId).addValue("id", id), PaymentGatewayRequestStore::row)
                .stream().findFirst();
    }

    /** Only one transaction at a time works on this key (a payment id, a credit note), until it ends. */
    public void serialize(UUID tenantId, String key) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:k, 0))",
                new MapSqlParameterSource("k", tenantId + ":online-payment:" + key), rs -> {
                });
    }

    public void bill(UUID tenantId, UUID id, UUID invoiceId, String invoiceNo, BigDecimal billed, UUID by, Instant now) {
        jdbc.update("""
                update payment_gateway_request set invoice_id = :invoice, invoice_no = :no, billed_amount = :billed,
                    updated_at = :now, updated_by = coalesce(:by, updated_by), version = version + 1
                 where tenant_id = :t and id = :id""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("invoice", invoiceId)
                        .addValue("no", invoiceNo).addValue("billed", billed).addValue("now", Timestamp.from(now))
                        .addValue("by", by, Types.OTHER));
    }

    /**
     * {@code show}: UNBILLED (paid, on no bill and not all refunded), PAID, REFUNDED (anything sent back) or ALL. Requests
     * that never became a payment link are left out.
     */
    public List<Request> page(UUID tenantId, Collection<UUID> branches, String show, LocalDate from, LocalDate to, int offset, int limit) {
        return jdbc.query("select r.* " + FROM + " order by r.created_at desc, r.id offset :offset limit :limit",
                filter(tenantId, branches, show, from, to).addValue("offset", offset).addValue("limit", limit),
                PaymentGatewayRequestStore::row);
    }

    public long count(UUID tenantId, Collection<UUID> branches, String show, LocalDate from, LocalDate to) {
        Long n = jdbc.queryForObject("select count(*) " + FROM, filter(tenantId, branches, show, from, to), Long.class);
        return n == null ? 0 : n;
    }

    private static final String FROM = """
            from payment_gateway_request r
            cross join lateral (select coalesce(sum(f.amount), 0) as back from payment_gateway_refund f
                where f.request_id = r.id and f.tenant_id = r.tenant_id and f.status <> 'FAILED') f
            where r.tenant_id = :t and r.branch_id in (:branches) and r.status not in ('STARTING', 'FAILED')
              and (cast(:from as date) is null or (r.created_at at time zone 'Asia/Kolkata')::date >= :from)
              and (cast(:to as date) is null or (r.created_at at time zone 'Asia/Kolkata')::date <= :to)
              and case :show when 'UNBILLED' then r.status = 'PAID' and r.invoice_id is null and f.back < r.amount
                             when 'PAID' then r.status = 'PAID' when 'REFUNDED' then f.back > 0 else true end""";

    private static MapSqlParameterSource filter(UUID tenantId, Collection<UUID> branches, String show, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("t", tenantId)
                .addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches).addValue("show", show)
                .addValue("from", from == null ? null : Date.valueOf(from), Types.DATE)
                .addValue("to", to == null ? null : Date.valueOf(to), Types.DATE);
    }

    /**
     * Moves an unfinished request on. A finished one never changes, except that money which arrived after the request was
     * cancelled or ran out is still recorded. False when nothing changed. {@code by} is null when Razorpay told us.
     */
    public boolean move(UUID tenantId, UUID id, String status, String kind, String linkId, String url, String paymentId, Instant paidAt,
            UUID by, Instant now) {
        return jdbc.update("""
                update payment_gateway_request set status = :status, kind = coalesce(:kind, kind), provider_link_id = coalesce(:link, provider_link_id),
                    url = coalesce(:url, url), provider_payment_id = :payment, paid_at = :paidAt, updated_at = :now,
                    updated_by = coalesce(:by, updated_by), version = version + 1
                 where tenant_id = :t and id = :id and status <> :status
                   and (status in ('STARTING', 'WAITING') or (:status = 'PAID' and status in ('CANCELLED', 'EXPIRED')))""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("status", status)
                        .addValue("kind", kind, Types.VARCHAR).addValue("link", linkId, Types.VARCHAR).addValue("url", url, Types.VARCHAR)
                        .addValue("payment", paymentId, Types.VARCHAR)
                        .addValue("paidAt", paidAt == null ? null : Timestamp.from(paidAt), Types.TIMESTAMP)
                        .addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER)) == 1;
    }

    private static Request row(ResultSet rs, int n) throws SQLException {
        Timestamp paid = rs.getTimestamp("paid_at");
        return new Request(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getBigDecimal("amount"), rs.getString("kind"), rs.getString("provider_link_id"), rs.getString("url"),
                rs.getString("status"), rs.getString("provider_payment_id"), paid == null ? null : paid.toInstant(),
                rs.getTimestamp("created_at").toInstant(), rs.getObject("invoice_id", UUID.class), rs.getString("invoice_no"),
                rs.getBigDecimal("billed_amount"));
    }
}
