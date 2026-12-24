package com.setupsworks.marunthagam.security;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;

/**
 * Keeps the 403 exactly as before, and tells the security rules (SEC-07, "cross-tenant attempt") when a signed-in
 * token reaches for the other realm: a business token on /platform/**, or a staff token anywhere else.
 */
final class CrossRealmDeniedHandler implements AccessDeniedHandler {

    private static final String PLATFORM_PATH = "/api/v1/platform/";

    private final ApplicationEventPublisher events;
    private final AccessDeniedHandler fallback = new AccessDeniedHandlerImpl();

    CrossRealmDeniedHandler(ApplicationEventPublisher events) {
        this.events = events;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException denied)
            throws IOException, ServletException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            boolean staff = JwtTokenService.isPlatform(jwt.getToken());
            boolean platformPath = request.getRequestURI().startsWith(PLATFORM_PATH);
            if (staff != platformPath) {
                events.publishEvent(new SecuritySignal(SecuritySignal.CROSS_REALM, tenantOf(jwt), userOf(jwt),
                        RateLimitFilter.clientIp(request),
                        staff ? "Staff token used on a business endpoint" : "Business token used on a platform endpoint"));
            }
        }
        fallback.handle(request, response, denied);
    }

    private static UUID userOf(JwtAuthenticationToken jwt) {
        return uuid(jwt.getToken().getSubject());
    }

    private static UUID tenantOf(JwtAuthenticationToken jwt) {
        return uuid(jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_TENANT));
    }

    private static UUID uuid(String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
