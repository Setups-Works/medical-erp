package com.setupsworks.marunthagam.security;

import java.time.Duration;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Abuse limits (SEC-10). App Service has no nginx in front, so the API enforces them itself. Every value comes from
 * configuration (application.yml / env); nothing is hard-coded. A scope with capacity 0 (or no value) is off.
 *
 * <ul>
 *   <li>{@code rules}: per-IP limits for one public endpoint (login, sign-up, invitation links...).</li>
 *   <li>{@code ip}: per-IP ceiling across all /api requests.</li>
 *   <li>{@code user}, {@code tenant}: ceilings for signed-in traffic, counted after the token is verified.</li>
 *   <li>{@code maxRequestBytes}: largest non-multipart body (by Content-Length); multipart uploads are capped by
 *       {@code spring.servlet.multipart.*}. 0 = off.</li>
 * </ul>
 */
@ConfigurationProperties("meno.rate-limit")
public record RateLimitProperties(@DefaultValue("true") boolean enabled, Map<String, Rule> rules, Scope ip,
        Scope user, Scope tenant, @DefaultValue("0") long maxRequestBytes) {

    public RateLimitProperties {
        rules = rules == null ? Map.of() : Map.copyOf(rules);
    }

    /** {@code capacity} requests per {@code window} for {@code method path} (exact path, or {@code *} per segment). */
    public record Rule(String method, String path, int capacity, Duration window) {
    }

    /** {@code capacity} requests per {@code window} for one key (an IP, a user, a tenant). */
    public record Scope(int capacity, Duration window) {

        public boolean active() {
            return capacity > 0 && window != null && !window.isZero() && !window.isNegative();
        }
    }

    static boolean active(Scope scope) {
        return scope != null && scope.active();
    }
}
