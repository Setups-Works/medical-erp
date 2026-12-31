package com.setupsworks.marunthagam.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the request filter needs of a business's security policy (PLT-35): which roles must have a passkey (and the grace they have), whether counter billing needs a registered device, who has a passkey and which
 * devices are active. Read straight from the database with a short memory (a change takes effect within {@link #TTL}; the policy page evicts at once on the instance that saved it).
 */
@Component
public class TenantPolicyGate {

    static final Duration TTL = Duration.ofSeconds(15);
    private static final TypeReference<java.util.List<String>> LIST = new TypeReference<>() { };

    /** {@code enforcedFrom} is when the passkey rule was switched on (null when no role is required). */
    public record Policy(Set<String> mfaRoles, int graceDays, Instant enforcedFrom, boolean bindDevices) {
    }

    private record Entry<T>(Instant at, T value) {
    }

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final Clock clock;
    private final Map<UUID, Entry<Policy>> policies = new ConcurrentHashMap<>();
    private final Map<UUID, Entry<Boolean>> passkeys = new ConcurrentHashMap<>();

    TenantPolicyGate(JdbcTemplate jdbc, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    public Policy policy(UUID tenantId) {
        Instant now = clock.instant();
        Entry<Policy> e = policies.get(tenantId);
        if (e != null && e.at().plus(TTL).isAfter(now)) {
            return e.value();
        }
        Policy p = TenantContext.callAsSystem(() -> jdbc.query("select mfa_roles::text, mfa_grace_days, mfa_enforced_from, bind_counter_devices from tenant_security_policy where tenant_id = ?",
                rs -> rs.next() ? new Policy(new HashSet<>(json.readValue(rs.getString(1), LIST)), rs.getInt(2), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant(), rs.getBoolean(4)) : new Policy(Set.of(), 0, null, false), tenantId));
        policies.put(tenantId, new Entry<>(now, p));
        return p;
    }

    public boolean hasPasskey(UUID userId) {
        Instant now = clock.instant();
        Entry<Boolean> e = passkeys.get(userId);
        if (e != null && e.at().plus(TTL).isAfter(now)) {
            return e.value();
        }
        boolean has = Boolean.TRUE.equals(TenantContext.callAsSystem(() -> jdbc.queryForObject("select exists (select 1 from user_passkey where user_id = ?)", Boolean.class, userId)));
        passkeys.put(userId, new Entry<>(now, has));
        return has;
    }

    public boolean deviceActive(UUID tenantId, UUID deviceId) {
        return Boolean.TRUE.equals(TenantContext.callAsSystem(() -> jdbc.queryForObject("select exists (select 1 from device where tenant_id = ? and id = ? and status = 'ACTIVE')", Boolean.class, tenantId, deviceId)));
    }

    /** Forgets what is remembered for this business (the policy page calls it after a save) and for this person's passkeys. */
    public void evict(UUID tenantId) {
        policies.remove(tenantId);
        passkeys.clear();
    }
}
