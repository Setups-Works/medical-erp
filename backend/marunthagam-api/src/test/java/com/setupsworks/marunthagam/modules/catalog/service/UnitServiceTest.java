package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateUnitRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateUnitRequest;
import com.setupsworks.marunthagam.modules.catalog.mapper.UnitMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

/** UnitService rules without a database: normalisation, unchanged saves, version and duplicate handling. */
class UnitServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final UnitRepository units = mock(UnitRepository.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final UnitService service = new UnitService(units, Mappers.getMapper(UnitMapper.class), audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void savesGiveTheUnitBack() {
        when(units.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void codeIsTrimmedAndUpperCasedAndNameSpacesTidied() {
        var unit = as(() -> service.create(new CreateUnitRequest(" ml ", " Milli  \t litre ", true)));

        assertThat(unit.code()).isEqualTo("ML");
        assertThat(unit.name()).isEqualTo("Milli litre");
        assertThat(unit.allowsDecimal()).isTrue();
        assertThat(unit.active()).isTrue();
        assertThat(unit.updatedAt()).isEqualTo(NOW);
        verify(audit).record(any(AuditEvent.class));
    }

    @Test
    void unchangedSaveWritesNothing() {
        Unit tablet = stored(2);

        var unit = as(() -> service.update(tablet.getId(), new UpdateUnitRequest(" tab ", "Tablet  ", false, true), 2));

        assertThat(unit.version()).isEqualTo(2);
        verify(units, never()).saveAndFlush(any());
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void staleVersionIsAConflict() {
        Unit tablet = stored(2);

        assertCode("COMMON_VERSION_CONFLICT",
                () -> service.update(tablet.getId(), new UpdateUnitRequest("TAB", "Tabs", false, true), 1));
        verify(units, never()).saveAndFlush(any());
    }

    @Test
    void unknownUnitIsNotFound() {
        assertCode("CATALOG_UNIT_NOT_FOUND",
                () -> service.update(UUID.randomUUID(), new UpdateUnitRequest("TAB", "Tablet", false, true), 0));
    }

    @Test
    void takenCodeIsCheckedBeforeTheName() {
        when(units.codeTaken(eq(tenantId), eq("TAB"), any())).thenReturn(true);
        when(units.nameTaken(eq(tenantId), eq("Tablet"), any())).thenReturn(true);

        assertCode("CATALOG_UNIT_CODE_TAKEN", () -> service.create(new CreateUnitRequest("tab", "Tablet", false)));
        verify(units, never()).saveAndFlush(any());
    }

    @Test
    void aRaceOnTheNameIndexIsANameConflict() {
        when(units.saveAndFlush(any())).thenThrow(duplicate("ux_unit_tenant_name"));

        assertCode("CATALOG_UNIT_NAME_TAKEN", () -> service.create(new CreateUnitRequest("TAB", "Tablet", false)));
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void aRaceOnTheCodeIndexIsACodeConflict() {
        Unit tablet = stored(0);
        when(units.saveAndFlush(any())).thenThrow(duplicate("uq_unit_tenant_code"));

        assertCode("CATALOG_UNIT_CODE_TAKEN",
                () -> service.update(tablet.getId(), new UpdateUnitRequest("BOX", "Tablet", false, true), 0));
    }

    @Test
    void aMedicinesNewUnitGetsTheNextFreeCode() {
        when(units.findByNameOrCode(tenantId, "Strip of ten")).thenReturn(List.of());
        when(units.codeTaken(eq(tenantId), eq("STRIPOFTEN"), any())).thenReturn(true);

        Unit unit = as(() -> service.findOrAdd(" Strip of  ten"));

        assertThat(unit.getCode()).isEqualTo("STRIPOFTE2");
        assertThat(unit.getName()).isEqualTo("Strip of ten");
        verify(audit).record(any(AuditEvent.class));
    }

    private Unit stored(long version) {
        Unit unit = new Unit(tenantId, "TAB", "Tablet", false, userId, NOW);
        ReflectionTestUtils.setField(unit, "version", version);
        when(units.findForUpdate(tenantId, unit.getId())).thenReturn(Optional.of(unit));
        return unit;
    }

    private static DataIntegrityViolationException duplicate(String index) {
        return new DataIntegrityViolationException("could not execute statement",
                new IllegalStateException("duplicate key value violates unique constraint \"" + index + "\""));
    }

    private void assertCode(String code, java.util.function.Supplier<?> work) {
        assertThatThrownBy(() -> as(work))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    private <T> T as(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenantId, userId, work);
    }
}
