package com.setupsworks.marunthagam.modules.taxation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The service's decisions with the store mocked: permission first, order of checks, no write and no audit on no-ops. */
class TaxRateServiceTest {

    private final TaxRateStore store = mock(TaxRateStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC);
    private final TaxRateService service = new TaxRateService(store, permissions, audit, clock, mock(ApprovalGate.class));

    private final UUID tenant = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final LocalDate from = LocalDate.of(2026, 1, 1);

    private TaxRateStore.Row row(LocalDate validTo, long version) {
        return new TaxRateStore.Row(id, new BigDecimal("7.5000"), new BigDecimal("0.0000"), from, validTo, 0,
                clock.instant(), version);
    }

    private <T> T asTenant(java.util.function.Supplier<T> body) {
        return TenantContext.callAs(tenant, UUID.randomUUID(), body);
    }

    @BeforeEach
    void setUp() {
        when(store.find(tenant, id, true)).thenReturn(Optional.of(row(null, 3)));
    }

    @Test
    void permissionIsCheckedBeforeAnythingElse() {
        doThrow(new MarunthagamException(org.springframework.http.HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require(TaxRateService.MANAGE);
        assertThatThrownBy(() -> asTenant(() -> service.endDate(id, from, 3))).isInstanceOf(MarunthagamException.class);
        verify(store, never()).find(any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void staleVersionIsAConflict() {
        assertThatThrownBy(() -> asTenant(() -> service.endDate(id, from.plusDays(5), 2)))
                .isInstanceOf(MarunthagamException.class).extracting(e -> ((MarunthagamException) e).code())
                .isEqualTo("COMMON_VERSION_CONFLICT");
        verify(store, never()).updateValidTo(any(), any(), any(), any(), any());
    }

    @Test
    void sameEndDateWritesNothingAndAuditsNothing() {
        when(store.find(tenant, id, true)).thenReturn(Optional.of(row(from.plusDays(10), 3)));
        TaxRateService.TaxRate r = asTenant(() -> service.endDate(id, from.plusDays(10), 3));
        assertThat(r.version()).isEqualTo(3);
        verify(store, never()).updateValidTo(any(), any(), any(), any(), any());
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void endDateBeforeStartIsRejected() {
        assertThatThrownBy(() -> asTenant(() -> service.endDate(id, from.minusDays(1), 3)))
                .isInstanceOf(MarunthagamException.class).extracting(e -> ((MarunthagamException) e).code())
                .isEqualTo("TAX_PERIOD_INVALID");
    }

    @Test
    void endDateBeforeAnHsnMappingStartIsRejected() {
        when(store.latestMappingStart(tenant, id)).thenReturn(Optional.of(from.plusDays(30)));
        assertThatThrownBy(() -> asTenant(() -> service.endDate(id, from.plusDays(10), 3)))
                .isInstanceOf(MarunthagamException.class).extracting(e -> ((MarunthagamException) e).code())
                .isEqualTo("TAX_RATE_PERIOD_MISMATCH");
    }

    @Test
    void overlapIsRefusedBeforeWriting() {
        when(store.overlaps(any(), any(), any(), any(), any(), any())).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.endDate(id, from.plusDays(10), 3)))
                .isInstanceOf(MarunthagamException.class).extracting(e -> ((MarunthagamException) e).code())
                .isEqualTo("TAX_RATE_OVERLAP");
        verify(store, never()).updateValidTo(any(), any(), any(), any(), any());
    }

    @Test
    void createChecksDuplicateBeforeOverlap() {
        when(store.startTaken(any(), any(), any(), any())).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.create(
                new TaxRateService.NewRate("7.50", null, from, null)))).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("TAX_RATE_DUPLICATE");
        verify(store, never()).overlaps(any(), any(), any(), any(), any(), any());
    }
}
