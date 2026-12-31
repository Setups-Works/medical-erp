package com.setupsworks.marunthagam.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
 * Keeps a support session (PLT-15) to what the owner agreed: reading only, and only while the grant is active. Any
 * request that is not a plain read is refused with SUPPORT_READ_ONLY; a read is admitted only when the gate records it.
 * Ordinary tokens pass straight through.
 */
class SupportSessionFilter extends OncePerRequestFilter {

    private static final Set<String> READS = Set.of("GET", "HEAD");

    private final SupportSessionGate gate;

    SupportSessionFilter(SupportSessionGate gate) {
        this.gate = gate;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt) || !JwtTokenService.isSupport(jwt.getToken())) {
            chain.doFilter(request, response);
            return;
        }
        if (!READS.contains(request.getMethod())) {
            refuse(response, "SUPPORT_READ_ONLY", "This is a read-only support session. Nothing can be changed in it.");
            return;
        }
        UUID tenant = UUID.fromString(jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_TENANT));
        UUID grant = UUID.fromString(jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_SUPPORT_GRANT));
        UUID staff = UUID.fromString(jwt.getToken().getSubject());
        String name = jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_SUPPORT_NAME);
        // Path only, never the query string: it can carry a customer's name or phone.
        if (!gate.admit(tenant, grant, staff, name == null || name.isBlank() ? "Marunthagam support" : name,
                request.getMethod() + " " + request.getRequestURI())) {
            refuse(response, "SUPPORT_ACCESS_ENDED", "The business's support access has ended.");
            return;
        }
        chain.doFilter(request, response);
    }

    private static void refuse(HttpServletResponse response, String code, String detail) throws IOException {
        response.setStatus(403);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"https://meno.app/problems/support-session\",\"title\":\"Forbidden\","
                + "\"status\":403,\"detail\":\"" + detail + "\",\"code\":\"" + code + "\"}");
    }
}
