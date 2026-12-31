package com.setupsworks.marunthagam.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The per-tenant ceiling is shared by all users of a tenant and does not touch another tenant. */
class AuthenticatedRateLimitFilterTest {

    private final UUID tenantA = UUID.randomUUID();
    private final UUID tenantB = UUID.randomUUID();

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private static RateLimitProperties props(int user, int tenant) {
        return new RateLimitProperties(true, null, null, new RateLimitProperties.Scope(user, Duration.ofMinutes(1)),
                new RateLimitProperties.Scope(tenant, Duration.ofMinutes(1)), 0);
    }

    private int call(AuthenticatedRateLimitFilter filter, UUID tenant) throws Exception {
        TenantContext.set(tenant, UUID.randomUUID());
        var response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/x"), response, new MockFilterChain());
        TenantContext.clear();
        return response.getStatus();
    }

    @Test
    void tenantCeilingIsSharedByItsUsersAndIsolatedFromOtherTenants() throws Exception {
        var clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        var filter = new AuthenticatedRateLimitFilter(props(100, 3), clock);
        // A new random user each call: only the tenant ceiling can stop these.
        for (int i = 0; i < 3; i++) {
            assertThat(call(filter, tenantA)).isEqualTo(200);
        }
        assertThat(call(filter, tenantA)).isEqualTo(429);
        assertThat(call(filter, tenantB)).isEqualTo(200);
    }

    @Test
    void zeroCapacityTurnsAScopeOff() throws Exception {
        var clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        var filter = new AuthenticatedRateLimitFilter(props(0, 0), clock);
        for (int i = 0; i < 20; i++) {
            assertThat(call(filter, tenantA)).isEqualTo(200);
        }
    }

    @Test
    void windowResetsAfterItExpires() throws Exception {
        var now = new java.util.concurrent.atomic.AtomicLong(Instant.parse("2026-12-01T10:00:00Z").toEpochMilli());
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return Instant.ofEpochMilli(now.get()); }
        };
        var filter = new AuthenticatedRateLimitFilter(props(100, 1), clock);
        assertThat(call(filter, tenantA)).isEqualTo(200);
        assertThat(call(filter, tenantA)).isEqualTo(429);
        now.addAndGet(61_000);
        assertThat(call(filter, tenantA)).isEqualTo(200);
    }
}
