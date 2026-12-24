package com.setupsworks.marunthagam.modules.identity.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Per-role discount caps (V202612021210). Plain JDBC: the key is (tenant, role) and the writes are conditional on the
 * version, so two screens saving at once can't both win. Every statement names the tenant; RLS is the safety net.
 */
@Repository
public class RoleDiscountLimitStore {

    /** A stored cap; {@code maxDiscountPct} null = cleared (no role-level cap). */
    public record Limit(BigDecimal maxDiscountPct, long version) {
    }

    private final JdbcTemplate jdbc;

    RoleDiscountLimitStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Limit> all(UUID tenantId) {
        Map<String, Limit> out = new HashMap<>();
        jdbc.query("select role, max_discount_pct, version from role_discount_limit where tenant_id = ?",
                rs -> {
                    out.put(rs.getString(1), new Limit(rs.getBigDecimal(2), rs.getLong(3)));
                }, tenantId);
        return out;
    }

    public Optional<Limit> find(UUID tenantId, String role) {
        return Optional.ofNullable(all(tenantId).get(role));
    }

    /** A user with several roles is bounded by the strictest configured cap across those roles. */
    public Optional<BigDecimal> maxForUser(UUID tenantId, UUID userId) {
        return Optional.ofNullable(jdbc.queryForObject("""
                select min(l.max_discount_pct)
                  from user_role ur
                  join app_user u on u.id = ur.user_id and u.tenant_id = ?
                  join role_discount_limit l on l.tenant_id = u.tenant_id and l.role = ur.role
                 where u.id = ? and u.tenant_id = ? and l.max_discount_pct is not null""",
                BigDecimal.class, tenantId, userId, tenantId));
    }

    /**
     * Stores the cap if the row is still at {@code expectedVersion} (0 = no row yet). Returns false when someone
     * else got there first.
     */
    public boolean save(UUID tenantId, String role, BigDecimal pct, long expectedVersion, UUID by, Instant now) {
        Timestamp at = Timestamp.from(now);
        if (expectedVersion == 0 && find(tenantId, role).isEmpty()) {
            try {
                jdbc.update("""
                        insert into role_discount_limit (tenant_id, role, max_discount_pct, created_at, created_by,
                                                         updated_at, updated_by, version)
                        values (?, ?, ?, ?, ?, ?, ?, 1)""", tenantId, role, pct, at, by, at, by);
                return true;
            } catch (DuplicateKeyException e) {
                return false;
            }
        }
        return jdbc.update("""
                update role_discount_limit set max_discount_pct = ?, updated_at = ?, updated_by = ?, version = version + 1
                 where tenant_id = ? and role = ? and version = ?""", pct, at, by, tenantId, role, expectedVersion) == 1;
    }
}
