package com.setupsworks.meno.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditPeople;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.tenancy.domain.PracticeSession;
import com.setupsworks.meno.modules.tenancy.domain.Tenant;
import com.setupsworks.meno.modules.tenancy.repository.PracticeSessionRepository;
import com.setupsworks.meno.modules.tenancy.repository.PracticeTourStore;
import com.setupsworks.meno.modules.tenancy.repository.PracticeTourStore.TourStep;
import com.setupsworks.meno.modules.tenancy.repository.TenantRepository;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Practice mode (AUT-12, onboarding "Practice" step): the session lifecycle and the guided-tour progress. It creates
 * NO sample data and NO practice documents: billing, purchase, returns and the day book do not exist yet, and the
 * shared masters carry no practice flag, so anything inserted now would mix into the pharmacy's real data
 * (ONBOARDING.md rule 5). Each tour step stays "not available" until its module ships.
 * Rules (this task's own, for Prakalya to confirm): one active session per business; steps can be done in any order,
 * only while available; ending a session clears nothing else and marks the onboarding step PRACTICE done.
 * Reads need {@code tenancy.practice.view}, writes {@code tenancy.practice.manage}.
 */
@Service
public class PracticeService {

    public static final String VIEW = "tenancy.practice.view";
    public static final String MANAGE = "tenancy.practice.manage";
    static final String PRACTICE_STEP = "PRACTICE";

    private final PracticeSessionRepository sessions;
    private final PracticeTourStore tour;
    private final TenantRepository tenants;
    private final OnboardingService onboarding;
    private final AuditPeople people;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PracticeService(PracticeSessionRepository sessions, PracticeTourStore tour, TenantRepository tenants,
            OnboardingService onboarding, AuditPeople people, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.sessions = sessions;
        this.tour = tour;
        this.tenants = tenants;
        this.onboarding = onboarding;
        this.people = people;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Schema(name = "PracticeStatus")
    public enum Status { NOT_STARTED, ACTIVE, ENDED }

    @Schema(name = "PracticeSessionView")
    public record SessionView(UUID id, Instant startedAt, String startedByName, Instant endedAt) {
    }

    @Schema(name = "PracticeStepView")
    public record StepView(String code, int sortOrder, String title, String description, String needsFeature,
            boolean available, boolean completed, Instant completedAt) {
    }

    public record PracticeView(Status status, SessionView session, List<StepView> steps) {
    }

    @Transactional(readOnly = true)
    public PracticeView get() {
        permissions.require(VIEW);
        return view(TenantContext.requireTenantId());
    }

    @Transactional
    public PracticeView start() {
        permissions.require(MANAGE);
        UUID tenantId = editableTenant();
        if (sessions.findFirstByTenantIdAndStatus(tenantId, PracticeSession.Status.ACTIVE).isPresent()) {
            throw alreadyActive();
        }
        UUID by = TenantContext.userId().orElse(null);
        PracticeSession session;
        try {
            session = sessions.saveAndFlush(PracticeSession.start(tenantId, by, clock.instant()));
        } catch (DataIntegrityViolationException e) {
            throw alreadyActive(); // two starts at once: the partial unique index let only one through
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRACTICE_SESSION, session.getId(),
                "Started practice mode").after(Map.of("status", session.getStatus().name())));
        return view(tenantId);
    }

    @Transactional
    public PracticeView completeStep(String code) {
        permissions.require(MANAGE);
        UUID tenantId = editableTenant();
        TourStep step = tour.step(code).orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND,
                "PRACTICE_STEP_UNKNOWN", "This practice step doesn't exist."));
        PracticeSession session = activeSession(tenantId);
        if (!step.available()) {
            throw new MenoException(HttpStatus.CONFLICT, "PRACTICE_STEP_NOT_AVAILABLE",
                    "This step needs " + step.needsFeature() + ", which isn't built yet.");
        }
        UUID by = TenantContext.userId().orElse(null);
        if (tour.complete(tenantId, session.getId(), step.code(), by, clock.instant())) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("step", step.code());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRACTICE_SESSION, session.getId(),
                    "Finished practice step " + step.title()).after(after));
        }
        return view(tenantId);
    }

    @Transactional
    public PracticeView end() {
        permissions.require(MANAGE);
        UUID tenantId = editableTenant();
        PracticeSession session = activeSession(tenantId);
        session.end(TenantContext.userId().orElse(null), clock.instant());
        sessions.saveAndFlush(session);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRACTICE_SESSION, session.getId(),
                "Ended practice mode").before(Map.of("status", "ACTIVE")).after(Map.of("status", "ENDED")));
        onboarding.markDone(tenantId, PRACTICE_STEP);
        return view(tenantId);
    }

    private PracticeView view(UUID tenantId) {
        Optional<PracticeSession> latest = sessions.findFirstByTenantIdOrderByStartedAtDescIdDesc(tenantId);
        Map<String, Instant> done = latest.map(s -> tour.completed(tenantId, s.getId())).orElse(Map.of());
        List<StepView> steps = tour.steps().stream().map(s -> new StepView(s.code(), s.sortOrder(), s.title(),
                s.description(), s.needsFeature(), s.available(), done.containsKey(s.code()), done.get(s.code())))
                .toList();
        if (latest.isEmpty()) {
            return new PracticeView(Status.NOT_STARTED, null, steps);
        }
        PracticeSession s = latest.get();
        String starter = s.getStartedBy() == null ? null : people.names(tenantId).get(s.getStartedBy());
        return new PracticeView(s.isActive() ? Status.ACTIVE : Status.ENDED,
                new SessionView(s.getId(), s.getStartedAt(), starter, s.getEndedAt()), steps);
    }

    private PracticeSession activeSession(UUID tenantId) {
        return sessions.findFirstByTenantIdAndStatus(tenantId, PracticeSession.Status.ACTIVE)
                .orElseThrow(() -> new MenoException(HttpStatus.CONFLICT, "PRACTICE_NOT_ACTIVE",
                        "Practice mode isn't on. Start practice first."));
    }

    /** The current tenant's id, refusing changes once the business is live (practice belongs to set-up). */
    private UUID editableTenant() {
        UUID tenantId = TenantContext.requireTenantId();
        Tenant tenant = tenants.findById(tenantId).orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND,
                "TENANCY_TENANT_NOT_FOUND", "Business not found."));
        if (tenant.isLive()) {
            throw new MenoException(HttpStatus.CONFLICT, "TENANCY_ALREADY_LIVE",
                    "Set-up is finished, so practice mode is closed.");
        }
        return tenantId;
    }

    private static MenoException alreadyActive() {
        return new MenoException(HttpStatus.CONFLICT, "PRACTICE_ALREADY_ACTIVE",
                "Practice mode is already on.");
    }
}
