package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.setupsworks.marunthagam.modules.reporting.repository.OwnerDigestStore;
import com.setupsworks.marunthagam.security.JwtTokenService;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Every few minutes: sends the owner digests that are due (NTF-07). Each runs as the person who saved the setting (a short-lived sign-in made from their current roles, so what they may not see is left out and a
 * disabled person's digest stops). One business failing does not stop the others.
 */
@Component
class OwnerDigestJob {

    private static final Logger log = LoggerFactory.getLogger(OwnerDigestJob.class);

    private final OwnerDigestService service;
    private final Clock clock;

    OwnerDigestJob(OwnerDigestService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(cron = "${meno.reporting.owner-digest.cron:0 */10 * * * *}", zone = "Asia/Kolkata")
    void run() {
        List<OwnerDigestStore.Due> due = TenantContext.callAsSystem(service::due);
        for (OwnerDigestStore.Due d : due) {
            try {
                TenantContext.callAs(d.tenantId(), d.userId(), () -> {
                    List<String> roles = service.rolesOf(d.tenantId(), d.userId());
                    SecurityContext previous = SecurityContextHolder.getContext();
                    Instant now = clock.instant();
                    Jwt jwt = Jwt.withTokenValue("digest").header("alg", "none").subject(d.userId().toString()).claim(JwtTokenService.CLAIM_ROLES, roles).issuedAt(now).expiresAt(now.plus(Duration.ofMinutes(10))).build();
                    SecurityContext context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
                    SecurityContextHolder.setContext(context);
                    try {
                        service.runScheduled(d.tenantId());
                    } finally {
                        SecurityContextHolder.setContext(previous);
                    }
                    return null;
                });
            } catch (RuntimeException e) {
                log.error("owner digest failed for tenant {}", d.tenantId(), e);
            }
        }
    }
}
