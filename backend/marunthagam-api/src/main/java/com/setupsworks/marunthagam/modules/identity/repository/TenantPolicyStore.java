package com.setupsworks.marunthagam.modules.identity.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code tenant_security_policy} and {@code key_rotation} over plain JDBC (PLT-35, PLT-36), explicit tenant ids so sign-in (no tenant context yet) can read the policy. */
@Repository
public class TenantPolicyStore {

    /** {@code mfaRoles} is a JSON array as stored. */
    public record Policy(int minPasswordLength, boolean requireUpper, boolean requireLower, boolean requireDigit, boolean requireSymbol, int idleMinutes, int sessionMaxHours, String mfaRoles, int mfaGraceDays, Instant mfaEnforcedFrom,
            boolean bindCounterDevices, long version) {
    }

    public record Role(String code, String label) {
    }

    public record Rotation(UUID id, String vault, String activeKeyId, int rowsMoved, String status, String message, String by, Instant at) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    TenantPolicyStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Policy> find(UUID tenantId) {
        return jdbc.query("select min_password_length, require_upper, require_lower, require_digit, require_symbol, idle_minutes, session_max_hours, mfa_roles::text as roles, mfa_grace_days, mfa_enforced_from, bind_counter_devices, version from tenant_security_policy where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), (rs, n) -> new Policy(rs.getInt("min_password_length"), rs.getBoolean("require_upper"), rs.getBoolean("require_lower"), rs.getBoolean("require_digit"), rs.getBoolean("require_symbol"),
                        rs.getInt("idle_minutes"), rs.getInt("session_max_hours"), rs.getString("roles"), rs.getInt("mfa_grace_days"), rs.getTimestamp("mfa_enforced_from") == null ? null : rs.getTimestamp("mfa_enforced_from").toInstant(),
                        rs.getBoolean("bind_counter_devices"), rs.getLong("version"))).stream().findFirst();
    }

    public void insert(UUID tenantId, Policy p, UUID by, Instant now) {
        jdbc.update("""
                insert into tenant_security_policy (tenant_id, min_password_length, require_upper, require_lower, require_digit, require_symbol, idle_minutes, session_max_hours, mfa_roles, mfa_grace_days, mfa_enforced_from, bind_counter_devices, updated_at, updated_by)
                values (:t, :len, :u, :l, :d, :s, :idle, :sess, cast(:roles as jsonb), :grace, :from, :bind, :now, :by)""", params(tenantId, p, by, now));
    }

    public boolean update(UUID tenantId, Policy p, long version, UUID by, Instant now) {
        return jdbc.update("""
                update tenant_security_policy set min_password_length = :len, require_upper = :u, require_lower = :l, require_digit = :d, require_symbol = :s, idle_minutes = :idle, session_max_hours = :sess, mfa_roles = cast(:roles as jsonb),
                       mfa_grace_days = :grace, mfa_enforced_from = :from, bind_counter_devices = :bind, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and version = :v""", params(tenantId, p, by, now).addValue("v", version)) == 1;
    }

    private static MapSqlParameterSource params(UUID tenantId, Policy p, UUID by, Instant now) {
        return new MapSqlParameterSource("t", tenantId).addValue("len", p.minPasswordLength()).addValue("u", p.requireUpper()).addValue("l", p.requireLower()).addValue("d", p.requireDigit()).addValue("s", p.requireSymbol())
                .addValue("idle", p.idleMinutes()).addValue("sess", p.sessionMaxHours()).addValue("roles", p.mfaRoles()).addValue("grace", p.mfaGraceDays()).addValue("from", p.mfaEnforcedFrom() == null ? null : Timestamp.from(p.mfaEnforcedFrom()))
                .addValue("bind", p.bindCounterDevices()).addValue("now", Timestamp.from(now)).addValue("by", by);
    }

    /** The roles that can register a passkey (the only ones that can be required to use one). */
    public List<Role> passkeyRoles(String permission) {
        return jdbc.query("select r.code, r.label from role r join role_permission rp on rp.role = r.code and rp.permission_code = :p order by r.sort_order", new MapSqlParameterSource("p", permission), (rs, n) -> new Role(rs.getString("code"), rs.getString("label")));
    }

    public void insertRotation(UUID tenantId, UUID id, String vault, String activeKeyId, int rows, String status, String message, UUID by, Instant now) {
        jdbc.update("insert into key_rotation (id, tenant_id, vault, active_key_id, rows_moved, status, message, started_by, at) values (:id, :t, :v, :k, :r, :s, :m, :by, :now)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("v", vault).addValue("k", activeKeyId).addValue("r", rows).addValue("s", status).addValue("m", message == null ? null : message.substring(0, Math.min(200, message.length()))).addValue("by", by).addValue("now", Timestamp.from(now)));
    }

    public List<Rotation> rotations(UUID tenantId, int limit) {
        return jdbc.query("select k.id, k.vault, k.active_key_id, k.rows_moved, k.status, k.message, u.full_name, k.at from key_rotation k left join app_user u on u.id = k.started_by where k.tenant_id = :t order by k.at desc, k.id limit :limit",
                new MapSqlParameterSource("t", tenantId).addValue("limit", limit), (rs, n) -> new Rotation(rs.getObject("id", UUID.class), rs.getString("vault"), rs.getString("active_key_id"), rs.getInt("rows_moved"), rs.getString("status"), rs.getString("message"), rs.getString("full_name"), rs.getTimestamp("at").toInstant()));
    }

    public Optional<Instant> lastRotation(UUID tenantId) {
        return jdbc.queryForList("select max(at) from key_rotation where tenant_id = :t and status = 'DONE'", new MapSqlParameterSource("t", tenantId), Timestamp.class).stream().filter(java.util.Objects::nonNull).map(Timestamp::toInstant).findFirst();
    }
}
