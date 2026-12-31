package com.setupsworks.marunthagam.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

/**
 * The door for API keys (ADM-12). On every call it asks the database whether the key still works, so revoking one, or
 * deactivating the person who made it, takes effect at once. What a scope opens is Marunthagam's own list ({@code api_scope},
 * {@code api_scope_endpoint}) and is remembered for a short while.
 */
@Component
public class ApiClientGate {

    private static final Duration TTL = Duration.ofMinutes(1);
    /** Expiry dates are Indian calendar days. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    /** A key that works right now. */
    public record Active(UUID id, UUID tenantId, UUID ownerId, String name, List<String> scopes, int requestsPerMinute,
            List<String> allowedIps, LocalDate expiresOn) {
    }

    private record Endpoint(String method, String path) {
    }

    private record Scopes(Map<String, Set<String>> permissions, Map<String, List<Endpoint>> endpoints, Instant loadedAt) {
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final AntPathMatcher paths = new AntPathMatcher();
    private volatile Scopes scopes;

    ApiClientGate(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** The key, unless it was revoked, has expired or its owner no longer works here. */
    public Optional<Active> active(UUID tenantId, UUID id) {
        return TenantContext.callAsSystem(() -> jdbc.query("""
                select c.id, c.tenant_id, c.owner_id, c.name, c.scopes, c.requests_per_minute, c.allowed_ips, c.expires_on
                  from api_client c join app_user u on u.id = c.owner_id and u.tenant_id = c.tenant_id
                 where c.tenant_id = ? and c.id = ? and c.revoked_at is null and u.status = 'ACTIVE'
                   and (c.expires_on is null or c.expires_on >= ?)""",
                (rs, n) -> new Active(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getString(4), strings(rs.getArray(5)), rs.getInt(6),
                        strings(rs.getArray(7)), rs.getObject(8, LocalDate.class)),
                tenantId, id, today()).stream().findFirst());
    }

    /** The caller's address without a port; what {@link #ipAllowed} compares. */
    public static String clientIp(jakarta.servlet.http.HttpServletRequest request) {
        return RateLimitFilter.clientIp(request);
    }

    public static boolean ipAllowed(List<String> allowed, String ip) {
        if (allowed.isEmpty()) {
            return true;
        }
        return allowed.stream().anyMatch(a -> {
            try {
                return new IpAddressMatcher(a).matches(ip);
            } catch (IllegalArgumentException e) {
                return false;
            }
        });
    }

    /** True when one of {@code scopeCodes} opens this call. */
    boolean opens(Collection<String> scopeCodes, String method, String path) {
        Map<String, List<Endpoint>> endpoints = scopes().endpoints();
        return scopeCodes.stream().flatMap(s -> endpoints.getOrDefault(s, List.of()).stream())
                .anyMatch(e -> e.method().equals("HEAD".equals(method) ? "GET" : method) && paths.match(e.path(), path));
    }

    Set<String> permissions(Collection<String> scopeCodes) {
        Map<String, Set<String>> permissions = scopes().permissions();
        return scopeCodes.stream().flatMap(s -> permissions.getOrDefault(s, Set.of()).stream())
                .collect(Collectors.toSet());
    }

    /** Counts one call; {@code status} is the answer the caller got. */
    void record(UUID tenantId, UUID id, int status) {
        Instant now = clock.instant();
        int refused = status >= 400 && status < 500 ? 1 : 0;
        int failed = status >= 500 ? 1 : 0;
        TenantContext.runAsSystem(() -> {
            jdbc.update("""
                    insert into api_client_usage (tenant_id, client_id, day, calls, refused, failed) values (?, ?, ?, 1, ?, ?)
                    on conflict (tenant_id, client_id, day) do update set calls = api_client_usage.calls + 1,
                        refused = api_client_usage.refused + excluded.refused, failed = api_client_usage.failed + excluded.failed""",
                    tenantId, id, today(), refused, failed);
            jdbc.update("update api_client set last_used_at = ? where tenant_id = ? and id = ?",
                    java.sql.Timestamp.from(now), tenantId, id);
        });
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private Scopes scopes() {
        Instant now = clock.instant();
        Scopes s = scopes;
        if (s == null || s.loadedAt().plus(TTL).isBefore(now)) {
            Map<String, Set<String>> permissions = new ConcurrentHashMap<>();
            jdbc.query("select code, permissions from api_scope",
                    rs -> {
                        permissions.put(rs.getString(1), Set.copyOf(strings(rs.getArray(2))));
                    });
            Map<String, List<Endpoint>> endpoints = new ConcurrentHashMap<>();
            jdbc.query("select scope_code, method, path from api_scope_endpoint",
                    rs -> {
                        endpoints.computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                                .add(new Endpoint(rs.getString(2), rs.getString(3)));
                    });
            s = new Scopes(permissions, endpoints, now);
            scopes = s;
        }
        return s;
    }

    private static List<String> strings(java.sql.Array a) throws java.sql.SQLException {
        return Arrays.asList((String[]) a.getArray());
    }
}
