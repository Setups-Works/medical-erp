package com.setupsworks.marunthagam.modules.audit.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Plain JDBC on {@code audit_stream_endpoint} (ADM-18): where a business's audit entries are posted to. */
@Repository
public class AuditStreamStore {

    public record Endpoint(UUID id, UUID tenantId, String label, String url, boolean enabled, String keyId,
            int secretVersion, long lastSeq, int failures, Instant nextAttemptAt, String lastStatus,
            Instant lastDeliveredAt, Instant createdAt) {
    }

    private static final String COLUMNS = "id, tenant_id, label, url, enabled, key_id, secret_version, last_seq, "
            + "failures, next_attempt_at, last_status, last_delivered_at, created_at";

    private static final RowMapper<Endpoint> MAPPER = (rs, i) -> new Endpoint(rs.getObject("id", UUID.class),
            rs.getObject("tenant_id", UUID.class), rs.getString("label"), rs.getString("url"),
            rs.getBoolean("enabled"), rs.getString("key_id"), rs.getInt("secret_version"), rs.getLong("last_seq"),
            rs.getInt("failures"), rs.getTimestamp("next_attempt_at").toInstant(), rs.getString("last_status"),
            rs.getTimestamp("last_delivered_at") == null ? null : rs.getTimestamp("last_delivered_at").toInstant(),
            rs.getTimestamp("created_at").toInstant());

    private final NamedParameterJdbcTemplate jdbc;

    AuditStreamStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Endpoint> list(UUID tenantId) {
        return jdbc.query("select " + COLUMNS + " from audit_stream_endpoint where tenant_id = :t order by label",
                new MapSqlParameterSource("t", tenantId), MAPPER);
    }

    public Optional<Endpoint> find(UUID tenantId, UUID id) {
        return jdbc.query("select " + COLUMNS + " from audit_stream_endpoint where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id), MAPPER).stream().findFirst();
    }

    public boolean labelTaken(UUID tenantId, String label, UUID exceptId) {
        Integer n = jdbc.queryForObject("""
                select count(*) from audit_stream_endpoint
                 where tenant_id = :t and lower(label) = lower(:l) and (cast(:x as uuid) is null or id <> :x)""",
                new MapSqlParameterSource("t", tenantId).addValue("l", label).addValue("x", exceptId), Integer.class);
        return n != null && n > 0;
    }

    public void insert(UUID tenantId, UUID id, String label, String url, String keyId, long startAfterSeq, UUID by) {
        jdbc.update("""
                insert into audit_stream_endpoint (id, tenant_id, label, url, key_id, last_seq, created_by, updated_by)
                values (:id, :t, :label, :url, :kid, :seq, :by, :by)""", new MapSqlParameterSource("id", id)
                .addValue("t", tenantId).addValue("label", label).addValue("url", url).addValue("kid", keyId)
                .addValue("seq", startAfterSeq).addValue("by", by));
    }

    /** Edit; a new address starts clean (failures reset), and turning it on again tries at once. */
    public void update(UUID tenantId, UUID id, String label, String url, boolean enabled, UUID by) {
        jdbc.update("""
                update audit_stream_endpoint
                   set label = :label, url = :url, enabled = :enabled, failures = 0, next_attempt_at = now(),
                       updated_at = now(), updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id""", new MapSqlParameterSource("t", tenantId).addValue("id", id)
                .addValue("label", label).addValue("url", url).addValue("enabled", enabled).addValue("by", by));
    }

    public void rotate(UUID tenantId, UUID id, String keyId, UUID by) {
        jdbc.update("""
                update audit_stream_endpoint
                   set secret_version = secret_version + 1, key_id = :kid, updated_at = now(), updated_by = :by,
                       version = version + 1
                 where tenant_id = :t and id = :id""", new MapSqlParameterSource("t", tenantId).addValue("id", id)
                .addValue("kid", keyId).addValue("by", by));
    }

    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from audit_stream_endpoint where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id));
    }

    // ---------- delivery (the job) ----------

    /** Endpoints that are on and due; run as system so the list spans businesses. */
    public List<Endpoint> due(Instant now, int limit) {
        return jdbc.query("select " + COLUMNS + " from audit_stream_endpoint where enabled and next_attempt_at <= :now "
                + "order by next_attempt_at limit :l", new MapSqlParameterSource("now", Timestamp.from(now))
                .addValue("l", limit), MAPPER);
    }

    /** Takes the endpoint for {@code lease}: false when another instance got there first. */
    public boolean claim(UUID tenantId, UUID id, Instant now, Instant until) {
        return jdbc.update("""
                update audit_stream_endpoint set next_attempt_at = :until
                 where tenant_id = :t and id = :id and enabled and next_attempt_at <= :now""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("now", Timestamp.from(now))
                        .addValue("until", Timestamp.from(until))) == 1;
    }

    /** Nothing to send: give the endpoint back, due again at the next poll. */
    public void release(UUID tenantId, UUID id, Instant now) {
        jdbc.update("update audit_stream_endpoint set next_attempt_at = :now where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("now", Timestamp.from(now)));
    }

    public void delivered(UUID tenantId, UUID id, long lastSeq, Instant now, String status) {
        jdbc.update("""
                update audit_stream_endpoint
                   set last_seq = :seq, failures = 0, next_attempt_at = :now, last_status = :status,
                       last_delivered_at = :now
                 where tenant_id = :t and id = :id""", new MapSqlParameterSource("t", tenantId).addValue("id", id)
                .addValue("seq", lastSeq).addValue("now", Timestamp.from(now)).addValue("status", status));
    }

    public void failed(UUID tenantId, UUID id, int failures, Instant retryAt, String status, boolean disable) {
        jdbc.update("""
                update audit_stream_endpoint
                   set failures = :f, next_attempt_at = :at, last_status = :status, enabled = enabled and not :off
                 where tenant_id = :t and id = :id""", new MapSqlParameterSource("t", tenantId).addValue("id", id)
                .addValue("f", failures).addValue("at", Timestamp.from(retryAt)).addValue("status", status)
                .addValue("off", disable));
    }
}
