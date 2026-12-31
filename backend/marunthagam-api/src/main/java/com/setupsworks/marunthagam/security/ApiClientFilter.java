package com.setupsworks.marunthagam.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps an API key's token (ADM-12) to what the business allowed: the key must still be valid, the call must come from an
 * allowed address, stay under the key's own ceiling and be one of the paths of its scopes. A write with an
 * {@code Idempotency-Key} happens once ({@link ApiIdempotency}). Every call is counted. A person's token passes straight through.
 */
class ApiClientFilter extends OncePerRequestFilter {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final ApiClientGate gate;
    private final ApiIdempotency idempotency;
    private final FixedWindowCounter counter;

    ApiClientFilter(ApiClientGate gate, ApiIdempotency idempotency, Clock clock) {
        this.gate = gate;
        this.idempotency = idempotency;
        this.counter = new FixedWindowCounter(clock);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt) || !JwtTokenService.isApiClient(jwt.getToken())) {
            chain.doFilter(request, response);
            return;
        }
        UUID tenant = UUID.fromString(jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_TENANT));
        UUID id = UUID.fromString(jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_API_CLIENT));
        ApiClientGate.Active key = gate.active(tenant, id).orElse(null);
        if (key == null) {
            refuse(response, 401, "API_KEY_INACTIVE", "This API key was revoked or has expired.");
            return;
        }
        int status = 500;
        try {
            admit(request, response, chain, key, JwtTokenService.scopes(jwt.getToken()));
            status = response.getStatus();
        } finally {
            gate.record(tenant, id, status);
        }
    }

    private void admit(HttpServletRequest request, HttpServletResponse response, FilterChain chain,
            ApiClientGate.Active key, List<String> tokenScopes) throws ServletException, IOException {
        if (!ApiClientGate.ipAllowed(key.allowedIps(), RateLimitFilter.clientIp(request))) {
            refuse(response, 403, "API_ADDRESS_NOT_ALLOWED", "This API key can't be used from this address.");
            return;
        }
        long wait = counter.hit(key.id().toString(), key.requestsPerMinute(), WINDOW);
        if (wait > 0) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(wait));
            refuse(response, 429, "API_RATE_LIMITED",
                    "This API key made more than " + key.requestsPerMinute() + " calls in a minute.");
            return;
        }
        // Both lists: a scope taken off the key must stop a token that still carries it.
        List<String> scopes = tokenScopes.stream().filter(key.scopes()::contains).toList();
        if (!gate.opens(scopes, request.getMethod(), request.getRequestURI())) {
            refuse(response, 403, "API_SCOPE_MISSING", "This API key isn't allowed to make this call.");
            return;
        }
        if (!ApiIdempotency.applies(request)) {
            chain.doFilter(request, response);
            return;
        }
        ApiIdempotency.Refusal no = idempotency.handle(key.tenantId(), key.id(), request, response, chain);
        if (no != null) {
            refuse(response, no.status(), no.code(), no.detail());
        }
    }

    private static void refuse(HttpServletResponse response, int status, String code, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"https://meno.app/problems/api-key\",\"title\":\"Refused\",\"status\":"
                + status + ",\"detail\":\"" + detail + "\",\"code\":\"" + code + "\"}");
    }
}
