package com.setupsworks.marunthagam.modules.tenancy.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCheck;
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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;

/** The practice rules in the service with the data layer mocked: states, blocked steps, permissions, races. */
class PracticeServiceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID PRACTICE = UUID.randomUUID();

    private final PracticeSessionRepository sessions = mock(PracticeSessionRepository.class);
    private final PracticeTourStore tour = mock(PracticeTourStore.class);
    private final PracticeCompanyService companies = mock(PracticeCompanyService.class);
    private final PracticeCompanyStore links = mock(PracticeCompanyStore.class);
    private final PracticeCheck billCheck = mock(PracticeCheck.class);
    private final TenantStatusGate gate = mock(TenantStatusGate.class);
    private final TenantRepository tenants = mock(TenantRepository.class);
    private final OnboardingService onboarding = mock(OnboardingService.class);
    private final AuditPeople people = mock(AuditPeople.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Tenant tenant = mock(Tenant.class);
    private PracticeService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-06T10:00:00Z"), ZoneOffset.UTC);
        service = new PracticeService(sessions, tour, companies, links, List.of(billCheck), tenants, onboarding, people,
                permissions, audit, gate, mock(PlatformTransactionManager.class), clock);
        when(billCheck.step()).thenReturn("BILL");
        when(billCheck.doneAt(PRACTICE)).thenReturn(Optional.empty());
        when(links.sourceOf(any())).thenReturn(Optional.empty());
        when(companies.create(any(), any())).thenReturn(PRACTICE);
        when(tour.step("BILL")).thenReturn(Optional.of(step("BILL", true)));
        when(tenants.findById(TENANT)).thenReturn(Optional.of(tenant));
        when(tour.steps()).thenReturn(List.of(step("PURCHASE", false), step("DEMO", true), step("BILL", true)));
        when(tour.step("PURCHASE")).thenReturn(Optional.of(step("PURCHASE", false)));
        when(tour.step("DEMO")).thenReturn(Optional.of(step("DEMO", true)));
        when(sessions.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static TourStep step(String code, boolean available) {
        return new TourStep(code, 1, "Title " + code, "Text", "billing", available);
    }

    private <T> T asOwner(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(TENANT, USER, work);
    }

    @Test
    void startMakesAnActiveSessionAndAuditsIt() {
        when(sessions.findFirstByTenantIdAndStatus(TENANT, PracticeSession.Status.ACTIVE)).thenReturn(Optional.empty());
        when(sessions.findFirstByTenantIdOrderByStartedAtDescIdDesc(TENANT)).thenReturn(Optional.empty());
        asOwner(() -> service.start());
        verify(permissions).require(PracticeService.MANAGE);
        verify(sessions).saveAndFlush(any(PracticeSession.class));
        verify(audit).record(any());
    }

    @Test
    void startWhileActiveIsAConflict() {
        PracticeSession active = PracticeSession.start(TENANT, PRACTICE, USER, Instant.now());
        when(sessions.findFirstByTenantIdAndStatus(TENANT, PracticeSession.Status.ACTIVE)).thenReturn(Optional.of(active));
        assertThatThrownBy(() -> asOwner(() -> service.start())).isInstanceOf(MarunthagamException.class)
                .hasMessage("Practice mode is already on.");
        verify(sessions, never()).saveAndFlush(any());
    }

    @Test
    void twoStartsAtOnceLoseToTheDatabaseIndex() {
        when(sessions.findFirstByTenantIdAndStatus(TENANT, PracticeSession.Status.ACTIVE)).thenReturn(Optional.empty());
        doThrow(new DataIntegrityViolationException("ux_practice_session_active")).when(sessions).saveAndFlush(any());
        assertThatThrownBy(() -> asOwner(() -> service.start())).isInstanceOf(MarunthagamException.class)
                .hasMessage("Practice mode is already on.");
    }

    @Test
    void aStepThatIsNotAvailableCannotBeMarkedDone() {
        PracticeSession active = PracticeSession.start(TENANT, PRACTICE, USER, Instant.now());
        when(sessions.findFirstByTenantIdAndStatus(TENANT, PracticeSession.Status.ACTIVE)).thenReturn(Optional.of(active));
        assertThatThrownBy(() -> asOwner(() -> service.completeStep("PURCHASE"))).isInstanceOf(MarunthagamException.class)
                .hasMessageContaining("needs billing");
        verify(tour, never()).complete(any(), any(), any(), any(), any());
    }

    @Test
    void anUnknownStepIsNotFoundAndNeedsNoSession() {
        when(tour.step("NOPE")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asOwner(() -> service.completeStep("NOPE"))).isInstanceOf(MarunthagamException.class)
                .hasMessage("This practice step doesn't exist.");
    }

    @Test
    void completingNeedsAnActiveSession() {
        when(sessions.findFirstByTenantIdAndStatus(TENANT, PracticeSession.Status.ACTIVE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asOwner(() -> service.completeStep("DEMO"))).isInstanceOf(MarunthagamException.class)
                .hasMessageContaining("Start practice first");
    }

    @Test
    void completingAnAvailableStepTwiceAuditsOnce() {
        PracticeSession active = PracticeSession.start(TENANT, PRACTICE, USER, Instant.now());
        when(sessions.findFirstByTenantIdAndStatus(TENANT, PracticeSession.Status.ACTIVE)).thenReturn(Optional.of(active));
        when(sessions.findFirstByTenantIdOrderByStartedAtDescIdDesc(TENANT)).thenReturn(Optional.of(active));
        when(tour.complete(any(), any(), any(), any(), any())).thenReturn(true, false);
        when(tour.completed(TENANT, active.getId())).thenReturn(Map.of());
        asOwner(() -> service.completeStep("DEMO"));
        asOwner(() -> service.completeStep("DEMO"));
        verify(audit).record(any());
    }

    @Test
    void aStepWithACheckNeedsItsDocument() {
        PracticeSession active = active();
        assertThatThrownBy(() -> asOwner(() -> service.completeStep("BILL"))).isInstanceOf(MarunthagamException.class)
                .hasMessageContaining("in the practice company first");
        Instant posted = Instant.parse("2026-12-06T09:30:00Z");
        when(billCheck.doneAt(PRACTICE)).thenReturn(Optional.of(posted));
        asOwner(() -> service.completeStep("BILL"));
        verify(tour).complete(TENANT, active.getId(), "BILL", USER, posted);
    }

    @Test
    void aPostedBillTicksItsStepByItself() {
        active();
        when(billCheck.doneAt(PRACTICE)).thenReturn(Optional.of(Instant.parse("2026-12-06T09:30:00Z")));
        var bill = asOwner(() -> service.get()).steps().stream().filter(s -> s.code().equals("BILL")).findFirst().orElseThrow();
        assertThat(bill.completed()).isTrue();
        assertThat(bill.automatic()).isTrue();
    }

    @Test
    void fromInsideThePracticeCompanyItAnswersForTheRealBusinessButCannotEndOrStart() {
        PracticeSession active = active();
        when(links.sourceOf(PRACTICE)).thenReturn(Optional.of(TENANT));
        var view = TenantContext.callAs(PRACTICE, UUID.randomUUID(), () -> service.get());
        assertThat(view.inside()).isTrue();
        assertThat(view.session().id()).isEqualTo(active.getId());
        for (Runnable refused : List.<Runnable>of(service::start, service::end)) {
            assertThatThrownBy(() -> TenantContext.callAs(PRACTICE, UUID.randomUUID(), () -> {
                refused.run();
                return null;
            })).isInstanceOf(MarunthagamException.class).hasMessageContaining("Leave practice first");
        }
    }

    @Test
    void endClosesTheCompanyAndMarksTheOnboardingStepDone() {
        active();
        assertThat(asOwner(() -> service.end()).status()).isEqualTo(PracticeService.Status.ENDED);
        verify(companies).close(PRACTICE, USER);
        verify(gate).forget(PRACTICE);
        verify(onboarding).markDone(TENANT, "PRACTICE");
    }

    private PracticeSession active() {
        PracticeSession active = PracticeSession.start(TENANT, PRACTICE, USER, Instant.now());
        when(sessions.findFirstByTenantIdAndStatus(TENANT, PracticeSession.Status.ACTIVE)).thenReturn(Optional.of(active));
        when(sessions.findFirstByTenantIdOrderByStartedAtDescIdDesc(TENANT)).thenReturn(Optional.of(active));
        when(sessions.findById(active.getId())).thenReturn(Optional.of(active));
        return active;
    }

    @Test
    void changesAreRefusedOnceTheBusinessIsLive() {
        when(tenant.isLive()).thenReturn(true);
        assertThatThrownBy(() -> asOwner(() -> service.start())).isInstanceOf(MarunthagamException.class)
                .hasMessageContaining("practice mode is closed");
    }

    @Test
    void withoutPermissionNothingHappens() {
        doThrow(new MarunthagamException(org.springframework.http.HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require(PracticeService.MANAGE);
        assertThatThrownBy(() -> asOwner(() -> service.start())).isInstanceOf(MarunthagamException.class);
        verify(sessions, never()).saveAndFlush(any());
    }
}
