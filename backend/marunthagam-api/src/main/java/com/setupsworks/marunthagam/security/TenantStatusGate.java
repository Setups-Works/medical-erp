package com.setupsworks.marunthagam.security;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Is this business suspended by Marunthagam staff? Asked on every tenant API call (a suspended business is refused at once,
 * not when its short token ends), so answers are kept for a few seconds per business and forgotten the moment staff
 * suspend or resume it on this server. A business with no row (never expected) is not blocked here: row level
 * security would show it nothing anyway.
 */
@Component
public class TenantStatusGate {

    private static final int MAX_ENTRIES = 10_000;

    private record Answer(boolean suspended, long expiresAtMillis) {
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Duration ttl;
    private final ConcurrentHashMap<UUID, Answer> answers = new ConcurrentHashMap<>();

    TenantStatusGate(JdbcTemplate jdbc, Clock clock,
            @Value("${meno.security.tenant-status-cache:PT5S}") Duration ttl) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.ttl = ttl;
    }

    public boolean isSuspended(UUID tenantId) {
        long now = clock.millis();
        Answer cached = answers.get(tenantId);
        if (cached != null && cached.expiresAtMillis() > now) {
            return cached.suspended();
        }
        boolean suspended = jdbc.queryForList("select status from tenant where id = ?", String.class, tenantId)
                .stream().anyMatch("SUSPENDED"::equals);
        if (answers.size() >= MAX_ENTRIES) {
            answers.clear();
        }
        answers.put(tenantId, new Answer(suspended, now + ttl.toMillis()));
        return suspended;
    }

    /** Called when staff change a business's status, so this server answers correctly from the next request. */
    public void forget(UUID tenantId) {
        answers.remove(tenantId);
    }
}
