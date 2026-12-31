package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.platform.repository.BusinessStore;
import com.setupsworks.marunthagam.modules.platform.repository.PlatformUserRepository;
import com.setupsworks.marunthagam.modules.platform.repository.SupportStore;
import com.setupsworks.marunthagam.modules.platform.repository.SupportStore.Grant;
import com.setupsworks.marunthagam.security.JwtTokenService;
import com.setupsworks.marunthagam.security.JwtTokenService.AccessToken;
import com.setupsworks.marunthagam.security.PlatformAccess;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Support impersonation with consent (PLT-15). Marunthagam staff may look at a business only while its owner has an active
 * support access grant for Marunthagam support (Set-up help). The session is read-only and short: a tenant-realm token for that
 * business that ends at the sooner of the session length ({@code meno.support.session-ttl}) and the grant's end, and
 * {@code SupportSessionFilter} checks the grant and records an event on every call. Opening one is a platform_change
 * row for staff and a support_access_event row the owner can read. An ASSIST grant still gives a read-only session:
 * changing data on a business's behalf is not built.
 */
@Service
public class SupportSessionService {

    static final String START = "platform.support.start";
    static final String VIEW = "platform.customer.view";

    @Schema(name = "PlatformSupportAccess")
    public record SupportAccess(boolean granted, String scope, Instant grantedAt, Instant expiresAt, String note) {
    }

    @Schema(name = "PlatformSupportSession")
    public record SupportSession(String accessToken, Instant expiresAt, long expiresIn, String businessName,
            String staffName, String scope) {
    }

    private final SupportStore store;
    private final BusinessStore businesses;
    private final PlatformUserRepository staff;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final JwtTokenService tokens;
    private final Duration sessionTtl;
    private final Clock clock;
    private final PrivilegedGate privileged;

    SupportSessionService(SupportStore store, BusinessStore businesses, PlatformUserRepository staff,
            PlatformAccess access, PlatformChangeLog changes, JwtTokenService tokens,
            @Value("${meno.support.session-ttl:PT30M}") Duration sessionTtl, Clock clock, PrivilegedGate privileged) {
        this.privileged = privileged;
        this.store = store;
        this.businesses = businesses;
        this.staff = staff;
        this.access = access;
        this.changes = changes;
        this.tokens = tokens;
        this.sessionTtl = sessionTtl;
        this.clock = clock;
    }

    /** Whether the business has allowed Marunthagam support to look, and until when. */
    @Transactional(readOnly = true)
    public SupportAccess state(UUID tenantId) {
        access.require(VIEW);
        requireBusiness(tenantId);
        return store.activeGrant(tenantId).map(g -> new SupportAccess(true, g.scope(), g.grantedAt(), g.expiresAt(),
                g.note())).orElse(new SupportAccess(false, null, null, null, null));
    }

    @Transactional
    public SupportSession open(UUID tenantId) {
        access.require(START);
        String business = requireBusiness(tenantId);
        UUID staffId = access.requireUserId();
        privileged.require("SUPPORT_SESSION", tenantId, business);
        var me = staff.findById(staffId).orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Please sign in."));
        Grant grant = store.open(tenantId, staffId, me.getFullName()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.CONFLICT, "SUPPORT_ACCESS_NOT_GRANTED",
                "This business hasn't allowed Marunthagam support to look at its account. Its owner can do that in Set-up help."));
        Instant now = clock.instant();
        Instant ends = now.plus(sessionTtl);
        if (grant.expiresAt().isBefore(ends)) {
            ends = grant.expiresAt();
        }
        AccessToken token = tokens.issueSupport(staffId, tenantId, me.getEmail(), me.getFullName(), grant.id(), ends);
        changes.record("SUPPORT_SESSION", tenantId.toString(), "Opened a read-only support session on " + business);
        return new SupportSession(token.value(), token.expiresAt(), token.expiresInSeconds(), business,
                me.getFullName(), grant.scope());
    }

    private String requireBusiness(UUID tenantId) {
        return businesses.find(tenantId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist.")).name();
    }
}
