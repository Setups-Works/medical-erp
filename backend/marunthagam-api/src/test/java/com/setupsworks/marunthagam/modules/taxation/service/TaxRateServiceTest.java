package com.setupsworks.marunthagam.modules.taxation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRate;
import com.setupsworks.marunthagam.modules.taxation.dto.request.CreateTaxRateRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TaxRateResponse;
import com.setupsworks.marunthagam.modules.taxation.mapper.TaxRateMapper;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRatePresetRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

/**
 * The service's decisions with the repository mocked: order of checks, no write and no audit on no-ops. The permission is
 * on the controller (RequestFlowTest, GstConfigurationIntegrationTest).
 */
class TaxRateServiceTest {

    private final TaxRateRepository rates = mock(TaxRateRepository.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC);
    private final TaxRateService service = new TaxRateService(rates, mock(TaxRatePresetRepository.class),
            Mappers.getMapper(TaxRateMapper.class), audit, clock, mock(ApprovalGate.class));

    private final UUID tenant = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final LocalDate from = LocalDate.of(2026, 1, 1);

    /** Not saved yet, so its version is 0. */
    private TaxRate rate(LocalDate validTo) {
        return new TaxRate(tenant, new BigDecimal("7.5000"), new BigDecimal("0.0000"), from, validTo, null, clock.instant());
    }

    private <T> T asTenant(java.util.function.Supplier<T> body) {
        return TenantContext.callAs(tenant, UUID.randomUUID(), body);
    }

    private void refused(LocalDate validTo, long version, String code) {
        assertThatThrownBy(() -> asTenant(() -> service.endDate(id, validTo, version)))
                .isInstanceOf(MarunthagamException.class).extracting(e -> ((MarunthagamException) e).code())
                .isEqualTo(code);
        verify(rates, never()).flush();
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @BeforeEach
    void setUp() {
        when(rates.findForUpdate(tenant, id)).thenReturn(Optional.of(rate(null)));
        when(rates.findLatestCodeStart(any(), any())).thenReturn(Optional.empty());
    }

    @Test
    void staleVersionIsAConflict() {
        refused(from.plusDays(5), 2, "COMMON_VERSION_CONFLICT");
    }

    @Test
    void sameEndDateWritesNothingAndAuditsNothing() {
        when(rates.findForUpdate(tenant, id)).thenReturn(Optional.of(rate(from.plusDays(10))));
        TaxRateResponse r = asTenant(() -> service.endDate(id, from.plusDays(10), 0));
        assertThat(r.version()).isZero();
        assertThat(r.rate()).isEqualTo("7.50");
        verify(rates, never()).flush();
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void endDateBeforeStartIsRejected() {
        refused(from.minusDays(1), 0, "TAX_PERIOD_INVALID");
    }

    @Test
    void endDateBeforeAnHsnMappingStartIsRejected() {
        when(rates.findLatestCodeStart(any(), any())).thenReturn(Optional.of(from.plusDays(30)));
        refused(from.plusDays(10), 0, "TAX_RATE_PERIOD_MISMATCH");
    }

    @Test
    void overlapIsRefusedBeforeWriting() {
        when(rates.overlaps(any(), any(), any(), any(), any(), any())).thenReturn(true);
        refused(from.plusDays(10), 0, "TAX_RATE_OVERLAP");
    }

    @Test
    void createChecksDuplicateBeforeOverlap() {
        when(rates.startTaken(any(), any(), any(), any())).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.create(new CreateTaxRateRequest("7.50", null, from, null))))
                .isInstanceOf(MarunthagamException.class).extracting(e -> ((MarunthagamException) e).code())
                .isEqualTo("TAX_RATE_DUPLICATE");
        verify(rates, never()).overlaps(any(), any(), any(), any(), any(), any());
    }
}
