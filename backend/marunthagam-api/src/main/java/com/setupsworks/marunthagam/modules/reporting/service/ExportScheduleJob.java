package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.setupsworks.marunthagam.modules.reporting.repository.ExportStore;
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
 * Every few minutes: sends the scheduled exports that are due (RPT-11). Each runs as the person who set it up (a short-lived sign-in made from their current roles, so a removed or disabled person's schedule
 * stops, and the permission checks are exactly theirs). One schedule or business failing does not stop the others.
 */
@Component
class ExportScheduleJob {

    private static final Logger log = LoggerFactory.getLogger(ExportScheduleJob.class);

    private final ExportStore store;
    private final ExportScheduleService schedules;
    private final ExportCentreProperties properties;
    private final Clock clock;

    ExportScheduleJob(ExportStore store, ExportScheduleService schedules, ExportCentreProperties properties, Clock clock) {
        this.store = store;
        this.schedules = schedules;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(cron = "${meno.reporting.export-centre.cron:0 */10 * * * *}", zone = "Asia/Kolkata")
    void run() {
        List<ExportStore.Due> due = TenantContext.callAsSystem(() -> store.dueSchedules(clock.instant(), properties.schedulesPerRun()));
        for (ExportStore.Due d : due) {
            try {
                TenantContext.callAs(d.tenantId(), d.createdBy(), () -> {
                    List<String> roles = store.rolesOfActiveUser(d.tenantId(), d.createdBy());
                    SecurityContext previous = SecurityContextHolder.getContext();
                    Instant now = clock.instant();
                    Jwt jwt = Jwt.withTokenValue("schedule").header("alg", "none").subject(d.createdBy().toString()).claim(JwtTokenService.CLAIM_ROLES, roles).issuedAt(now).expiresAt(now.plus(Duration.ofMinutes(10))).build();
                    SecurityContext context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
                    SecurityContextHolder.setContext(context);
                    try {
                        schedules.runDue(d.id());
                    } finally {
                        SecurityContextHolder.setContext(previous);
                    }
                    return null;
                });
            } catch (RuntimeException e) {
                log.error("scheduled export {} failed for tenant {}", d.id(), d.tenantId(), e);
            }
        }
    }
}
