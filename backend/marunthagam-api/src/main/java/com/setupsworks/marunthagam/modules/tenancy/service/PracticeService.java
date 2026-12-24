package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCheck;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantWentLive;
import com.setupsworks.marunthagam.modules.tenancy.domain.PracticeSession;
import com.setupsworks.marunthagam.modules.tenancy.domain.Tenant;
import com.setupsworks.marunthagam.modules.tenancy.repository.PracticeCompanyStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.PracticeSessionRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.PracticeTourStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.PracticeTourStore.TourStep;
import com.setupsworks.marunthagam.modules.tenancy.repository.TenantRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.security.TenantStatusGate;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Practice mode (AUT-12, onboarding "Practice" step): starting it makes a practice company of its own, a separate
 * tenant with sample medicines, a supplier and a customer ({@link PracticeCompanyService}), so nothing made there can
 * reach the pharmacy's bills, reports or GST figures. Ending it, or going live, closes that company.
 * The tour: a step with a {@link PracticeCheck} is done when its document really exists in the practice company; one
 * without (the day book) is marked by the screen that shows it. Steps can be done in any order.
 * One active session per business. Reads need {@code tenancy.practice.view}, writes {@code tenancy.practice.manage}.
 *
 * <p>No {@code @Transactional} here on purpose: the calls touch two tenants, and the tenant is read when a connection
 * is taken, so every piece opens its own transaction inside the scope it needs. The same calls work from inside the
 * practice company, where they answer for the business that is practising.
 */
@Service
public class PracticeService {

    public static final String VIEW = "tenancy.practice.view";
    public static final String MANAGE = "tenancy.practice.manage";
    static final String PRACTICE_STEP = "PRACTICE";
    private static final String ONE_ACTIVE = "ux_practice_session_active";

    private final PracticeSessionRepository sessions;
    private final PracticeTourStore tour;
    private final PracticeCompanyService companies;
    private final PracticeCompanyStore links;
    private final List<PracticeCheck> checks;
    private final TenantRepository tenants;
    private final OnboardingService onboarding;
    private final AuditPeople people;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TenantStatusGate gate;
    private final TransactionTemplate tx;
    private final Clock clock;

    PracticeService(PracticeSessionRepository sessions, PracticeTourStore tour, PracticeCompanyService companies,
            PracticeCompanyStore links, List<PracticeCheck> checks, TenantRepository tenants,
            OnboardingService onboarding, AuditPeople people, PermissionChecker permissions, AuditRecorder audit,
            TenantStatusGate gate, PlatformTransactionManager transactions, Clock clock) {
        this.sessions = sessions;
        this.tour = tour;
        this.companies = companies;
        this.links = links;
        this.checks = checks;
        this.tenants = tenants;
        this.onboarding = onboarding;
        this.people = people;
        this.permissions = permissions;
        this.audit = audit;
        this.gate = gate;
        // Always its own transaction: after a go-live commit the old connection still carries the old scope.
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    @Schema(name = "PracticeStatus")
    public enum Status { NOT_STARTED, ACTIVE, ENDED }

    @Schema(name = "PracticeSessionView")
    public record SessionView(UUID id, Instant startedAt, String startedByName, Instant endedAt) {
    }

    /** {@code automatic}: done by itself when the document exists; the others are marked by the screen. */
    @Schema(name = "PracticeStepView")
    public record StepView(String code, int sortOrder, String title, String description, String needsFeature,
            boolean available, boolean automatic, boolean completed, Instant completedAt) {
    }

    /** {@code inside}: the caller is working in the practice company now, not in the real business. */
    public record PracticeView(Status status, boolean inside, SessionView session, List<StepView> steps) {
    }

    /** The business that is practising, and who asks (nobody by id from inside: that person belongs to the other tenant). */
    private record Caller(UUID source, UUID user, boolean inside) {
    }

    public PracticeView get() {
        permissions.require(VIEW);
        return view(caller());
    }

    public PracticeView start() {
        permissions.require(MANAGE);
        Caller caller = caller();
        refuseInside(caller);
        UUID source = caller.source();
        tx.executeWithoutResult(s -> {
            Tenant tenant = tenants.findById(source).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                    "TENANCY_TENANT_NOT_FOUND", "Business not found."));
            if (tenant.isLive()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_ALREADY_LIVE",
                        "Set-up is finished, so practice mode is closed.");
            }
            if (sessions.findFirstByTenantIdAndStatus(source, PracticeSession.Status.ACTIVE).isPresent()) {
                throw alreadyActive();
            }
        });
        try {
            // The new company is another tenant: written outside this one's row-level scope, all of it or nothing.
            TenantContext.runAsSystem(() -> tx.executeWithoutResult(s -> {
                UUID practice = companies.create(source, caller.user());
                PracticeSession session = sessions.saveAndFlush(
                        PracticeSession.start(source, practice, caller.user(), clock.instant()));
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRACTICE_SESSION, session.getId(),
                        "Started practice mode").after(Map.of("status", session.getStatus().name()))
                        .by(source, caller.user()));
            }));
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(ONE_ACTIVE)) {
                throw alreadyActive(); // two starts at once: the partial unique index let only one through
            }
            throw e;
        }
        return view(caller);
    }

    public PracticeView completeStep(String code) {
        permissions.require(MANAGE);
        Caller caller = caller();
        TourStep step = tour.step(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRACTICE_STEP_UNKNOWN", "This practice step doesn't exist."));
        PracticeSession session = activeSession(caller);
        if (!step.available()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRACTICE_STEP_NOT_AVAILABLE",
                    "This step needs " + step.needsFeature() + ", which isn't built yet.");
        }
        Instant at = clock.instant();
        if (checks.stream().anyMatch(c -> c.step().equals(step.code()))) {
            at = found(session).get(step.code());
            if (at == null) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "PRACTICE_STEP_NOT_DONE",
                        "Do this step in the practice company first. It is ticked by itself.");
            }
        }
        Instant done = at;
        inSource(caller, () -> {
            if (tour.complete(caller.source(), session.getId(), step.code(), caller.user(), done)) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRACTICE_SESSION, session.getId(),
                        "Finished practice step " + step.title()).after(Map.of("step", step.code())));
            }
            return null;
        });
        return view(caller);
    }

    public PracticeView end() {
        permissions.require(MANAGE);
        Caller caller = caller();
        refuseInside(caller);
        close(activeSession(caller), caller.user(), "Ended practice mode");
        return view(caller);
    }

    /** Set-up is over: practice closes with it (ONBOARDING.md step 14). After the commit, so go-live never waits on it. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(TenantWentLive event) {
        Caller caller = new Caller(event.tenantId(), TenantContext.userId().orElse(null), false);
        inSource(caller, () -> sessions.findFirstByTenantIdAndStatus(event.tenantId(), PracticeSession.Status.ACTIVE))
                .ifPresent(s -> close(s, caller.user(), "Ended practice mode at go-live"));
    }

    private void close(PracticeSession active, UUID by, String summary) {
        UUID source = active.getTenantId();
        Map<String, Instant> found = found(active); // what was done stays on the tour after the company closes
        TenantContext.runAsSystem(() -> tx.executeWithoutResult(s -> {
            PracticeSession session = sessions.findById(active.getId()).filter(PracticeSession::isActive)
                    .orElseThrow(PracticeService::notActive);
            found.forEach((step, at) -> tour.complete(source, session.getId(), step, by, at));
            session.end(by, clock.instant());
            sessions.saveAndFlush(session);
            if (session.getPracticeTenantId() != null) {
                companies.close(session.getPracticeTenantId(), by);
            }
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRACTICE_SESSION, session.getId(), summary)
                    .before(Map.of("status", "ACTIVE")).after(Map.of("status", "ENDED")).by(source, by));
            onboarding.markDone(source, PRACTICE_STEP);
        }));
        if (active.getPracticeTenantId() != null) {
            gate.forget(active.getPracticeTenantId());
        }
    }

    private PracticeView view(Caller caller) {
        UUID source = caller.source();
        PracticeSession s = inSource(caller,
                () -> sessions.findFirstByTenantIdOrderByStartedAtDescIdDesc(source).orElse(null));
        Map<String, Instant> done = new HashMap<>();
        if (s != null) {
            if (s.isActive()) {
                done.putAll(found(s));
            }
            done.putAll(inSource(caller, () -> tour.completed(source, s.getId())));
        }
        List<StepView> steps = tour.steps().stream().map(t -> new StepView(t.code(), t.sortOrder(), t.title(),
                t.description(), t.needsFeature(), t.available(),
                checks.stream().anyMatch(c -> c.step().equals(t.code())), done.containsKey(t.code()),
                done.get(t.code()))).toList();
        if (s == null) {
            return new PracticeView(Status.NOT_STARTED, caller.inside(), null, steps);
        }
        String starter = s.getStartedBy() == null ? null
                : inSource(caller, () -> people.names(source)).get(s.getStartedBy());
        return new PracticeView(s.isActive() ? Status.ACTIVE : Status.ENDED, caller.inside(),
                new SessionView(s.getId(), s.getStartedAt(), starter, s.getEndedAt()), steps);
    }

    /** Step code to when its first document was posted in the practice company. */
    private Map<String, Instant> found(PracticeSession session) {
        UUID practice = session.getPracticeTenantId();
        Map<String, Instant> found = new HashMap<>();
        if (practice != null) {
            TenantContext.callAs(practice, null, () -> tx.execute(s -> {
                checks.forEach(c -> c.doneAt(practice).ifPresent(at -> found.put(c.step(), at)));
                return null;
            }));
        }
        return found;
    }

    private Caller caller() {
        UUID tenantId = TenantContext.requireTenantId();
        return links.sourceOf(tenantId).map(source -> new Caller(source, null, true))
                .orElseGet(() -> new Caller(tenantId, TenantContext.userId().orElse(null), false));
    }

    private <T> T inSource(Caller caller, Supplier<T> work) {
        return TenantContext.callAs(caller.source(), caller.user(), () -> tx.execute(s -> work.get()));
    }

    private PracticeSession activeSession(Caller caller) {
        return inSource(caller, () -> sessions.findFirstByTenantIdAndStatus(caller.source(),
                PracticeSession.Status.ACTIVE)).orElseThrow(PracticeService::notActive);
    }

    private static void refuseInside(Caller caller) {
        if (caller.inside()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRACTICE_INSIDE", "Leave practice first, then do this.");
        }
    }

    private static MarunthagamException notActive() {
        return new MarunthagamException(HttpStatus.CONFLICT, "PRACTICE_NOT_ACTIVE",
                "Practice mode isn't on. Start practice first.");
    }

    private static MarunthagamException alreadyActive() {
        return new MarunthagamException(HttpStatus.CONFLICT, "PRACTICE_ALREADY_ACTIVE",
                "Practice mode is already on.");
    }
}
