package com.setupsworks.marunthagam.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Two tenant security policies that act on every request (PLT-35). (1) A role the business made passkey-only: once its grace days are over, a person of that role with no passkey may only reach sign-in, the passkey
 * pages and the security centre, until they register one (403 AUTH_MFA_SETUP_REQUIRED). (2) Device binding: with it switched on, posting a bill needs the header {@code X-Meno-Device} naming an active registered
 * device of the business (403 SECURITY_DEVICE_REQUIRED). Everyone else passes straight through.
 */
class PolicyFilter extends OncePerRequestFilter {

    private static final String AUTH_PREFIX = "/api/v1/auth/";
    private static final List<String> SETUP_PATHS = List.of("/api/v1/security/passkeys", "/api/v1/security-centre");
    private static final Pattern BILL_POST = Pattern.compile("^/api/v1/sales/invoices(/[^/]+/post)?/?$");

    private final TenantPolicyGate gate;
    private final Clock clock;

    PolicyFilter(TenantPolicyGate gate, Clock clock) {
        this.gate = gate;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt) || JwtTokenService.isSupport(jwt.getToken()) || jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_TENANT) == null || request.getRequestURI().startsWith(AUTH_PREFIX)) {
            chain.doFilter(request, response);
            return;
        }
        UUID tenant = UUID.fromString(jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_TENANT));
        TenantPolicyGate.Policy policy = gate.policy(tenant);
        String path = request.getRequestURI();
        if (!policy.mfaRoles().isEmpty()) {
            List<String> roles = jwt.getToken().getClaimAsStringList(JwtTokenService.CLAIM_ROLES);
            boolean required = roles != null && roles.stream().anyMatch(policy.mfaRoles()::contains);
            boolean graceOver = policy.enforcedFrom() == null || policy.enforcedFrom().plus(Duration.ofDays(policy.graceDays())).isBefore(clock.instant());
            if (required && graceOver && SETUP_PATHS.stream().noneMatch(path::startsWith) && !gate.hasPasskey(UUID.fromString(jwt.getToken().getSubject()))) {
                refuse(response, "AUTH_MFA_SETUP_REQUIRED", "Your business requires a passkey for your role. Register one in the security centre to continue.");
                return;
            }
        }
        if (policy.bindDevices() && "POST".equals(request.getMethod()) && BILL_POST.matcher(path).matches()) {
            String header = request.getHeader("X-Meno-Device");
            boolean ok = false;
            if (header != null) {
                try {
                    ok = gate.deviceActive(tenant, UUID.fromString(header.trim()));
                } catch (IllegalArgumentException e) {
                    ok = false;
                }
            }
            if (!ok) {
                refuse(response, "SECURITY_DEVICE_REQUIRED", "Bills can only be posted from a registered counter device. Register this device first.");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static void refuse(HttpServletResponse response, String code, String detail) throws IOException {
        response.setStatus(403);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"https://meno.app/problems/security-policy\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"" + detail + "\",\"code\":\"" + code + "\"}");
    }
}
