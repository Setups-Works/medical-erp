package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.tenancy.domain.SupportGrantee;
import com.setupsworks.marunthagam.modules.tenancy.domain.SupportScope;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Set-up help rows (AUT-14): plain JDBC under the caller's RLS tenant, every query also naming {@code tenant_id}.
 * Every time (grant start, expiry, "is it active", time left) comes from the DATABASE clock ({@code now()}), never from
 * the client or the JVM: {@code active} is always {@code status = 'ACTIVE' and expires_at > now()}. Only the system /
 * future staff side writes {@code support_access_event}; this class only reads it.
 */
@Repository
public class HelpStore {

    public record CallRow(UUID id, String status, LocalDate preferredDate, String window, String phone, String language,
            String note, Instant requestedAt, long version, String helperName, Instant scheduledAt) {
    }

    /** {@code active} and {@code timeLeftSeconds} are computed by the database for this very statement. */
    public record GrantRow(UUID id, SupportScope scope, SupportGrantee grantedToKind, String partnerCode,
            String storedStatus, boolean active, int durationHours, Instant grantedAt, UUID grantedBy, Instant expiresAt,
            String note, Instant revokedAt, UUID revokedBy, long timeLeftSeconds, long version) {

        /** ACTIVE, REVOKED or EXPIRED, as the person should read it (an ACTIVE row past its time is EXPIRED). */
        public String effectiveStatus() {
            if (active) {
                return "ACTIVE";
            }
            return "REVOKED".equals(storedStatus) ? "REVOKED" : "EXPIRED";
        }
    }

    public record EventRow(UUID id, UUID grantId, Instant occurredAt, String actorName, String action, String entityType,
            String entityId, String summary) {
    }

    private static final String CALL_COLUMNS = "id, status, preferred_date, time_window, phone, language, note, "
            + "requested_at, version, helper_name, scheduled_at";

    private static final RowMapper<CallRow> CALL = (rs, n) -> new CallRow(rs.getObject("id", UUID.class),
            rs.getString("status"), rs.getObject("preferred_date", LocalDate.class), rs.getString("time_window"),
            rs.getString("phone"), rs.getString("language"), rs.getString("note"), instant(rs, "requested_at"),
            rs.getLong("version"), rs.getString("helper_name"), instant(rs, "scheduled_at"));

    private static final String GRANT_COLUMNS = "id, scope, granted_to_kind, partner_code, status, "
            + "(status = 'ACTIVE' and expires_at > now()) as active, duration_hours, granted_at, granted_by, expires_at, "
            + "note, revoked_at, revoked_by, greatest(0, floor(extract(epoch from (expires_at - now()))))::bigint "
            + "as time_left, version";

    private static final RowMapper<GrantRow> GRANT = (rs, n) -> new GrantRow(rs.getObject("id", UUID.class),
            SupportScope.valueOf(rs.getString("scope")), SupportGrantee.valueOf(rs.getString("granted_to_kind")),
            rs.getString("partner_code"), rs.getString("status"), rs.getBoolean("active"), rs.getInt("duration_hours"),
            instant(rs, "granted_at"), rs.getObject("granted_by", UUID.class), instant(rs, "expires_at"),
            rs.getString("note"), instant(rs, "revoked_at"), rs.getObject("revoked_by", UUID.class),
            rs.getLong("time_left"), rs.getLong("version"));

    private static final RowMapper<EventRow> EVENT = (rs, n) -> new EventRow(rs.getObject("id", UUID.class),
            rs.getObject("grant_id", UUID.class), instant(rs, "occurred_at"), rs.getString("actor_name"),
            rs.getString("action"), rs.getString("entity_type"), rs.getString("entity_id"), rs.getString("summary"));

    private final NamedParameterJdbcTemplate jdbc;

    HelpStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    /** The database's own "now", so every answer of one read agrees with the active / time-left columns. */
    public Instant databaseNow() {
        OffsetDateTime t = jdbc.queryForObject("select now()", new MapSqlParameterSource(), OffsetDateTime.class);
        return t == null ? Instant.now() : t.toInstant();
    }

    // ------------------------------------------------------------------ call requests

    public Optional<CallRow> openCall(UUID tenantId) {
        return jdbc.query("select " + CALL_COLUMNS + " from help_call_request where tenant_id = :tenantId "
                + "and status in ('REQUESTED', 'SCHEDULED')", tenant(tenantId), CALL).stream().findFirst();
    }

    public Optional<CallRow> call(UUID tenantId, UUID id) {
        return jdbc.query("select " + CALL_COLUMNS + " from help_call_request where tenant_id = :tenantId and id = :id",
                tenant(tenantId).addValue("id", id), CALL).stream().findFirst();
    }

    public UUID insertCall(UUID tenantId, UUID by, LocalDate preferredDate, String window, String phone,
            String language, String note) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into help_call_request (id, tenant_id, status, preferred_date, time_window, phone, language, note,
                    requested_at, requested_by, created_at, created_by, updated_at, updated_by, version)
                values (:id, :tenantId, 'REQUESTED', :date, :window, :phone, :language, :note,
                    now(), :by, now(), :by, now(), :by, 0)""",
                tenant(tenantId).addValue("id", id).addValue("date", preferredDate).addValue("window", window)
                        .addValue("phone", phone).addValue("language", language).addValue("note", note)
                        .addValue("by", by));
        return id;
    }

    /** True when this version was open and is now cancelled. */
    public boolean cancelCall(UUID tenantId, UUID id, long version, UUID by) {
        return jdbc.update("""
                update help_call_request set status = 'CANCELLED', cancelled_at = now(), cancelled_by = :by,
                    updated_at = now(), updated_by = :by, version = version + 1
                where tenant_id = :tenantId and id = :id and version = :version and status in ('REQUESTED', 'SCHEDULED')""",
                tenant(tenantId).addValue("id", id).addValue("version", version).addValue("by", by)) == 1;
    }

    // ------------------------------------------------------------------ support access grants

    /**
     * Marks ACTIVE grants whose time has passed as EXPIRED (the trigger allows exactly that and nothing earlier), so the
     * one-active-grant index never holds a dead grant. Time passing is not anyone's action: not audited.
     */
    public int settleExpired(UUID tenantId) {
        return jdbc.update("""
                update support_access_grant set status = 'EXPIRED', updated_at = now(), version = version + 1
                where tenant_id = :tenantId and status = 'ACTIVE' and expires_at <= now()""", tenant(tenantId));
    }

    /** Starts now (database clock) and ends {@code hours} later; returns the new grant id. */
    public UUID insertGrant(UUID tenantId, UUID by, SupportScope scope, SupportGrantee kind, String partnerCode,
            int hours, String note) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into support_access_grant (id, tenant_id, scope, granted_to_kind, partner_code, status, granted_at,
                    granted_by, duration_hours, expires_at, note, created_at, created_by, updated_at, updated_by, version)
                values (:id, :tenantId, :scope, :kind, :partnerCode, 'ACTIVE', now(), :by, :hours,
                    now() + make_interval(hours => :hours), :note, now(), :by, now(), :by, 0)""",
                tenant(tenantId).addValue("id", id).addValue("scope", scope.name()).addValue("kind", kind.name())
                        .addValue("partnerCode", partnerCode).addValue("by", by).addValue("hours", hours)
                        .addValue("note", note));
        return id;
    }

    /** Ends the grant now, only while it is still active (not expired) at this version. */
    public boolean revokeGrant(UUID tenantId, UUID id, long version, UUID by) {
        return jdbc.update("""
                update support_access_grant set status = 'REVOKED', revoked_at = now(), revoked_by = :by,
                    updated_at = now(), updated_by = :by, version = version + 1
                where tenant_id = :tenantId and id = :id and version = :version and status = 'ACTIVE'
                  and expires_at > now()""",
                tenant(tenantId).addValue("id", id).addValue("version", version).addValue("by", by)) == 1;
    }

    public Optional<GrantRow> grant(UUID tenantId, UUID id) {
        return jdbc.query("select " + GRANT_COLUMNS + " from support_access_grant where tenant_id = :tenantId "
                + "and id = :id", tenant(tenantId).addValue("id", id), GRANT).stream().findFirst();
    }

    /** The grant in force right now, if any (derived from the database clock, never from a stored flag alone). */
    public Optional<GrantRow> activeGrant(UUID tenantId) {
        return jdbc.query("select " + GRANT_COLUMNS + " from support_access_grant where tenant_id = :tenantId "
                + "and status = 'ACTIVE' and expires_at > now()", tenant(tenantId), GRANT).stream().findFirst();
    }

    /** Newest first. */
    public List<GrantRow> grants(UUID tenantId, int limit) {
        return jdbc.query("select " + GRANT_COLUMNS + " from support_access_grant where tenant_id = :tenantId "
                + "order by granted_at desc, id desc limit :limit", tenant(tenantId).addValue("limit", limit), GRANT);
    }

    // ------------------------------------------------------------------ support activity (read only here)

    public List<EventRow> events(UUID tenantId, int offset, int limit) {
        return jdbc.query("""
                select id, grant_id, occurred_at, actor_name, action, entity_type, entity_id, summary
                from support_access_event where tenant_id = :tenantId
                order by occurred_at desc, id desc offset :offset limit :limit""",
                tenant(tenantId).addValue("offset", offset).addValue("limit", limit), EVENT);
    }

    public long countEvents(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) from support_access_event where tenant_id = :tenantId",
                tenant(tenantId), Long.class);
        return n == null ? 0 : n;
    }
}
