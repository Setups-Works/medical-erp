package com.setupsworks.marunthagam.modules.developer.repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher.Sealed;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Webhooks of a business and the messages waiting for them or sent to them (V202612302800). */
@Repository
public class WebhookStore {

    private final JdbcTemplate jdbc;

    WebhookStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record EventType(String code, String label, String description, String path) {
    }

    /** {@code waiting} and {@code failed} count messages still kept. */
    public record Endpoint(UUID id, UUID tenantId, String name, String url, List<String> events, boolean enabled,
            String stoppedReason, int failures, String secretHint, Instant createdAt, long version, Instant lastDeliveredAt,
            long waiting, long failed) {
    }

    public record Delivery(UUID id, UUID tenantId, UUID endpointId, String eventType, UUID recordId, String status,
            int attempts, Instant nextAttemptAt, Instant lastAttemptAt, Integer answerStatus, String problem,
            Instant occurredAt) {
    }

    public List<EventType> eventTypes() {
        return jdbc.query("select code, label, description, path from webhook_event_type order by sort_order",
                (rs, n) -> new EventType(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    private static final String ENDPOINTS = """
            select e.*, max(d.last_attempt_at) filter (where d.status = 'DELIVERED') as last_delivered_at,
                   count(d.id) filter (where d.status = 'WAITING') as waiting,
                   count(d.id) filter (where d.status = 'FAILED') as failed
              from webhook_endpoint e left join webhook_delivery d on d.tenant_id = e.tenant_id and d.endpoint_id = e.id
             where e.tenant_id = ? %s group by e.id order by lower(e.name)""";

    public List<Endpoint> list(UUID tenantId) {
        return jdbc.query(ENDPOINTS.formatted(""), WebhookStore::endpoint, tenantId);
    }

    public Optional<Endpoint> find(UUID tenantId, UUID id) {
        return jdbc.query(ENDPOINTS.formatted("and e.id = ?"), WebhookStore::endpoint, tenantId, id).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID id, String name, String url, List<String> events, Sealed secret, String hint,
            UUID by, Instant now) {
        Timestamp at = Timestamp.from(now);
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    insert into webhook_endpoint (id, tenant_id, name, url, events, secret_cipher, secret_nonce, wrapped_data_key,
                        wrapping_key_id, secret_hint, created_at, created_by, updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""");
            ps.setObject(1, id);
            ps.setObject(2, tenantId);
            ps.setString(3, name);
            ps.setString(4, url);
            ps.setArray(5, con.createArrayOf("text", events.toArray()));
            ps.setBytes(6, secret.ciphertext());
            ps.setBytes(7, secret.nonce());
            ps.setBytes(8, secret.wrappedKey());
            ps.setString(9, secret.keyId());
            ps.setString(10, hint);
            ps.setTimestamp(11, at);
            ps.setObject(12, by);
            ps.setTimestamp(13, at);
            ps.setObject(14, by);
            return ps;
        });
    }

    /** Saving forgets earlier failures, so a webhook that was stopped starts afresh. */
    public boolean update(UUID tenantId, UUID id, long version, String name, String url, List<String> events,
            boolean enabled, UUID by, Instant now) {
        return jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    update webhook_endpoint set name = ?, url = ?, events = ?, enabled = ?, stopped_reason = null, failures = 0,
                           updated_at = ?, updated_by = ?, version = version + 1
                     where tenant_id = ? and id = ? and version = ?""");
            ps.setString(1, name);
            ps.setString(2, url);
            ps.setArray(3, con.createArrayOf("text", events.toArray()));
            ps.setBoolean(4, enabled);
            ps.setTimestamp(5, Timestamp.from(now));
            ps.setObject(6, by);
            ps.setObject(7, tenantId);
            ps.setObject(8, id);
            ps.setLong(9, version);
            return ps;
        }) == 1;
    }

    public void replaceSecret(UUID tenantId, UUID id, Sealed secret, String hint, UUID by, Instant now) {
        jdbc.update("""
                update webhook_endpoint set secret_cipher = ?, secret_nonce = ?, wrapped_data_key = ?, wrapping_key_id = ?,
                       secret_hint = ?, updated_at = ?, updated_by = ?, version = version + 1
                 where tenant_id = ? and id = ?""", secret.ciphertext(), secret.nonce(), secret.wrappedKey(), secret.keyId(),
                hint, Timestamp.from(now), by, tenantId, id);
    }

    public Sealed secret(UUID tenantId, UUID id) {
        return jdbc.queryForObject("""
                select secret_cipher, secret_nonce, wrapped_data_key, wrapping_key_id from webhook_endpoint
                 where tenant_id = ? and id = ?""",
                (rs, n) -> new Sealed(rs.getBytes(1), rs.getBytes(2), rs.getBytes(3), rs.getString(4)), tenantId, id);
    }

    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from webhook_endpoint where tenant_id = ? and id = ?", tenantId, id);
    }

    // ---------------------------------------------------------------- messages

    /** One waiting message for every webhook that wants this event. Nothing happens for a business without webhooks. */
    public void queue(UUID tenantId, String eventType, UUID recordId, Instant now) {
        Timestamp at = Timestamp.from(now);
        jdbc.update("""
                insert into webhook_delivery (id, tenant_id, endpoint_id, event_type, record_id, next_attempt_at, occurred_at)
                select gen_random_uuid(), tenant_id, id, ?, ?, ?, ? from webhook_endpoint
                 where tenant_id = ? and enabled and ? = any (events)""", eventType, recordId, at, at, tenantId, eventType);
    }

    public void queueOne(UUID tenantId, UUID id, UUID endpointId, String eventType, UUID recordId, Instant now) {
        Timestamp at = Timestamp.from(now);
        jdbc.update("""
                insert into webhook_delivery (id, tenant_id, endpoint_id, event_type, record_id, next_attempt_at, occurred_at)
                values (?, ?, ?, ?, ?, ?, ?)""", id, tenantId, endpointId, eventType, recordId, at, at);
    }

    private static final String DELIVERY = "select id, tenant_id, endpoint_id, event_type, record_id, status, attempts, "
            + "next_attempt_at, last_attempt_at, answer_status, problem, occurred_at from webhook_delivery ";

    /** {@code endpointId}, {@code event} and {@code status} may be null: all of them. */
    public List<Delivery> deliveries(UUID tenantId, UUID endpointId, String event, String status, int limit, int offset) {
        return jdbc.query(DELIVERY + WANTED + " order by occurred_at desc, id desc limit ? offset ?", WebhookStore::delivery,
                tenantId, endpointId, endpointId, event, event, status, status, limit, offset);
    }

    private static final String WANTED = "where tenant_id = ? and (?::uuid is null or endpoint_id = ?) "
            + "and (?::text is null or event_type = ?) and (?::text is null or status = ?)";

    public long countDeliveries(UUID tenantId, UUID endpointId, String event, String status) {
        Long n = jdbc.queryForObject("select count(*) from webhook_delivery " + WANTED, Long.class, tenantId, endpointId,
                endpointId, event, event, status, status);
        return n == null ? 0 : n;
    }

    public Optional<Delivery> findDelivery(UUID tenantId, UUID endpointId, UUID id) {
        return jdbc.query(DELIVERY + "where tenant_id = ? and endpoint_id = ? and id = ?", WebhookStore::delivery, tenantId,
                endpointId, id).stream().findFirst();
    }

    /** Sends a finished message once more, at the next run. */
    public void again(UUID tenantId, UUID id, Instant now) {
        jdbc.update("""
                update webhook_delivery set status = 'WAITING', attempts = 0, next_attempt_at = ?, problem = null
                 where tenant_id = ? and id = ? and status <> 'WAITING'""", Timestamp.from(now), tenantId, id);
    }

    /** Takes messages that are due, of webhooks that are on, so no other server sends them too. Runs as system. */
    public List<Delivery> claim(Instant now, Instant leaseUntil, int limit) {
        return jdbc.query("""
                update webhook_delivery d set next_attempt_at = ?
                 where d.id in (select w.id from webhook_delivery w join webhook_endpoint e on e.tenant_id = w.tenant_id and e.id = w.endpoint_id
                                 where w.status = 'WAITING' and w.next_attempt_at <= ? and e.enabled
                                 order by w.next_attempt_at limit ? for update of w skip locked)
                returning d.id, d.tenant_id, d.endpoint_id, d.event_type, d.record_id, d.status, d.attempts, d.next_attempt_at,
                          d.last_attempt_at, d.answer_status, d.problem, d.occurred_at""", WebhookStore::delivery,
                Timestamp.from(leaseUntil), Timestamp.from(now), limit);
    }

    public void delivered(Delivery d, int answer, Instant now) {
        jdbc.update("""
                update webhook_delivery set status = 'DELIVERED', attempts = attempts + 1, last_attempt_at = ?, answer_status = ?,
                       problem = null where tenant_id = ? and id = ?""", Timestamp.from(now), answer, d.tenantId(), d.id());
        jdbc.update("update webhook_endpoint set failures = 0 where tenant_id = ? and id = ? and failures > 0", d.tenantId(),
                d.endpointId());
    }

    /** {@code retryAt} null: no more tries. */
    public void notDelivered(Delivery d, Integer answer, String problem, Instant retryAt, Instant now) {
        jdbc.update("""
                update webhook_delivery set status = ?, attempts = attempts + 1, last_attempt_at = ?, answer_status = ?, problem = ?,
                       next_attempt_at = ? where tenant_id = ? and id = ?""", retryAt == null ? "FAILED" : "WAITING",
                Timestamp.from(now), answer, problem, Timestamp.from(retryAt == null ? now : retryAt), d.tenantId(), d.id());
    }

    /** Counts a message that failed for good; switches the webhook off at {@code stopAfter} in a row. */
    public void countFailure(UUID tenantId, UUID endpointId, int stopAfter, String reason) {
        jdbc.update("""
                update webhook_endpoint set failures = failures + 1, enabled = enabled and failures + 1 < ?,
                       stopped_reason = case when failures + 1 >= ? then ? else stopped_reason end
                 where tenant_id = ? and id = ?""", stopAfter, stopAfter, reason, tenantId, endpointId);
    }

    /** Runs as system. */
    public int purge(Instant before) {
        return jdbc.update("delete from webhook_delivery where status <> 'WAITING' and occurred_at < ?", Timestamp.from(before));
    }

    private static Endpoint endpoint(ResultSet rs, int n) throws SQLException {
        return new Endpoint(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getString("name"),
                rs.getString("url"), strings(rs.getArray("events")), rs.getBoolean("enabled"), rs.getString("stopped_reason"),
                rs.getInt("failures"), rs.getString("secret_hint"), instant(rs, "created_at"), rs.getLong("version"),
                instant(rs, "last_delivered_at"), rs.getLong("waiting"), rs.getLong("failed"));
    }

    private static Delivery delivery(ResultSet rs, int n) throws SQLException {
        return new Delivery(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("endpoint_id", UUID.class), rs.getString("event_type"), rs.getObject("record_id", UUID.class),
                rs.getString("status"), rs.getInt("attempts"), instant(rs, "next_attempt_at"), instant(rs, "last_attempt_at"),
                (Integer) rs.getObject("answer_status"), rs.getString("problem"), instant(rs, "occurred_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static List<String> strings(Array a) throws SQLException {
        return Arrays.asList((String[]) a.getArray());
    }
}
