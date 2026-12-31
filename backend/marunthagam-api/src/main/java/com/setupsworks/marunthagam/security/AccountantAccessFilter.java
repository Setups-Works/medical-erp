package com.setupsworks.marunthagam.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps an external accountant (PLT-27) to what the owner agreed: reading only, and only while the access is open. Any call that is not a plain read is refused with ACCOUNTANT_READ_ONLY; a read is
 * admitted only when the gate records it (so every view is on the owner's list). Sign-in, refresh and sign-out ({@code /api/v1/auth/}) pass. Everyone else passes straight through.
 */
class AccountantAccessFilter extends OncePerRequestFilter {

    private static final Set<String> READS = Set.of("GET", "HEAD");
    private static final String AUTH_PREFIX = "/api/v1/auth/";

    private final AccountantAccessGate gate;

    AccountantAccessFilter(AccountantAccessGate gate) {
        this.gate = gate;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt) || JwtTokenService.isSupport(jwt.getToken())) {
            chain.doFilter(request, response);
            return;
        }
        List<String> roles = jwt.getToken().getClaimAsStringList(JwtTokenService.CLAIM_ROLES);
        if (roles == null || !roles.contains(gate.role()) || request.getRequestURI().startsWith(AUTH_PREFIX)) {
            chain.doFilter(request, response);
            return;
        }
        if (!READS.contains(request.getMethod())) {
            refuse(response, "ACCOUNTANT_READ_ONLY", "Accountant access is read-only. Nothing can be changed.");
            return;
        }
        UUID tenant = UUID.fromString(jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_TENANT));
        UUID user = UUID.fromString(jwt.getToken().getSubject());
        // Path only, never the query string: it can carry a customer's name or phone.
        if (!gate.admit(tenant, user, request.getMethod(), request.getRequestURI())) {
            refuse(response, "ACCOUNTANT_ACCESS_ENDED", "Your access to this business has ended.");
            return;
        }
        chain.doFilter(request, response);
    }

    private static void refuse(HttpServletResponse response, String code, String detail) throws IOException {
        response.setStatus(403);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"https://meno.app/problems/accountant-access\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"" + detail + "\",\"code\":\"" + code + "\"}");
    }
}
