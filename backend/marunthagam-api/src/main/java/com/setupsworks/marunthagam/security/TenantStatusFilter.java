package com.setupsworks.marunthagam.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Refuses every API call of a suspended business (PLT-15), whatever its access token still says. Runs inside
 * {@link TenantContextFilter}; staff (platform) requests and requests with no token pass through.
 */
class TenantStatusFilter extends OncePerRequestFilter {

    private final TenantStatusGate gate;

    TenantStatusFilter(TenantStatusGate gate) {
        this.gate = gate;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var tenant = TenantContext.isPlatform() ? java.util.Optional.<java.util.UUID>empty() : TenantContext.tenantId();
        if (tenant.isPresent() && gate.isSuspended(tenant.get())) {
            response.setStatus(403);
            response.setContentType("application/problem+json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("""
                    {"type":"https://meno.app/problems/tenant-suspended","title":"Forbidden","status":403,\
                    "detail":"This business is suspended. Please contact Marunthagam support.","code":"TENANT_SUSPENDED"}""");
            return;
        }
        chain.doFilter(request, response);
    }
}
