package com.setupsworks.marunthagam.modules.identity.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** {@code user_pin} (PLT-10). Every query names the tenant, with RLS behind it. */
@Component
public class UserPinStore {

    public record Pin(String hash, int failedAttempts, Instant lockedUntil, Instant updatedAt) {
    }

    public record Owner(UUID userId, String fullName) {
    }

    private final JdbcTemplate jdbc;

    UserPinStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Pin> find(UUID tenantId, UUID userId) {
        return query(tenantId, userId, "");
    }

    /** As {@link #find}, holding the row until the transaction ends so parallel guesses are counted one after another. */
    public Optional<Pin> lock(UUID tenantId, UUID userId) {
        return query(tenantId, userId, " for update");
    }

    private Optional<Pin> query(UUID tenantId, UUID userId, String suffix) {
        return jdbc.query("select pin_hash, failed_attempts, locked_until, updated_at from user_pin where tenant_id = ? and user_id = ?" + suffix,
                (rs, n) -> new Pin(rs.getString(1), rs.getInt(2), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant(), rs.getTimestamp(4).toInstant()),
                tenantId, userId).stream().findFirst();
    }

    /** Sets or replaces the PIN; attempts and any lock start again. */
    public void save(UUID tenantId, UUID userId, String hash, Instant now) {
        jdbc.update("""
                insert into user_pin (tenant_id, user_id, pin_hash, created_at, created_by, updated_at, updated_by) values (?, ?, ?, ?, ?, ?, ?)
                on conflict (tenant_id, user_id) do update set pin_hash = excluded.pin_hash, failed_attempts = 0, locked_until = null,
                       updated_at = excluded.updated_at, updated_by = excluded.updated_by, version = user_pin.version + 1""",
                tenantId, userId, hash, Timestamp.from(now), userId, Timestamp.from(now), userId);
    }

    public void attempts(UUID tenantId, UUID userId, int failed, Instant lockedUntil) {
        jdbc.update("update user_pin set failed_attempts = ?, locked_until = ?, version = version + 1 where tenant_id = ? and user_id = ?",
                failed, lockedUntil == null ? null : Timestamp.from(lockedUntil), tenantId, userId);
    }

    public boolean delete(UUID tenantId, UUID userId) {
        return jdbc.update("delete from user_pin where tenant_id = ? and user_id = ?", tenantId, userId) > 0;
    }

    /** Active people with a PIN and no passkey (the business's passkey-only roles are filtered by the caller). */
    public List<Owner> owners(UUID tenantId) {
        return jdbc.query("""
                select u.id, u.full_name from user_pin p join app_user u on u.id = p.user_id and u.tenant_id = p.tenant_id
                 where p.tenant_id = ? and u.status = 'ACTIVE'
                   and not exists (select 1 from user_passkey k where k.tenant_id = p.tenant_id and k.user_id = p.user_id)
                 order by lower(u.full_name), u.id""",
                (rs, n) -> new Owner(rs.getObject(1, UUID.class), rs.getString(2)), tenantId);
    }

    public boolean hasPasskey(UUID tenantId, UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from user_passkey where tenant_id = ? and user_id = ?)", Boolean.class, tenantId, userId));
    }
}
