package com.setupsworks.marunthagam.security;

import java.io.IOException;
import java.time.Clock;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-user and per-tenant ceilings (SEC-10). Runs inside {@link TenantContextFilter}, so the user and tenant come
 * from the verified token, never from a header or body. A tenant ceiling stops one noisy pharmacy (or a stolen
 * token) from starving the others; the user ceiling stops one session from using the whole tenant allowance.
 * Platform staff requests have no tenant and are counted per user only.
 */
class AuthenticatedRateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AuthenticatedRateLimitFilter.class);

    private final RateLimitProperties properties;
    private final FixedWindowCounter counter;

    AuthenticatedRateLimitFilter(RateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.counter = new FixedWindowCounter(clock);
    }

    private static boolean apiClient() {
        return org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication()
                instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken jwt
                && JwtTokenService.isApiClient(jwt.getToken());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (properties.enabled()) {
            long retryAfter = 0;
            // An API key has its own ceiling (ApiClientFilter); it must not use up the one of the person who made it.
            var user = apiClient() ? java.util.Optional.<java.util.UUID>empty() : TenantContext.userId();
            var tenant = TenantContext.tenantId();
            if (RateLimitProperties.active(properties.user()) && user.isPresent()) {
                retryAfter = counter.hit("user|" + user.get(), properties.user().capacity(), properties.user().window());
                if (retryAfter > 0) {
                    log.warn("User rate limit hit (tenant {}, user {})", tenant.orElse(null), user.get());
                }
            }
            if (retryAfter == 0 && RateLimitProperties.active(properties.tenant()) && tenant.isPresent()) {
                retryAfter = counter.hit("tenant|" + tenant.get(), properties.tenant().capacity(),
                        properties.tenant().window());
                if (retryAfter > 0) {
                    log.warn("Tenant rate limit hit (tenant {})", tenant.get());
                }
            }
            if (retryAfter > 0) {
                RateLimitFilter.reject(response, retryAfter);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
