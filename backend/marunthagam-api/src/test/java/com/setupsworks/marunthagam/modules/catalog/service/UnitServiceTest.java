package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitStore;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitStore.Row;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitStore.Values;
import com.setupsworks.marunthagam.modules.catalog.service.UnitService.UnitChange;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

/** UnitService rules without a database: normalisation, unchanged saves, version and duplicate handling. */
class UnitServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final UnitStore store = mock(UnitStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final UnitService service = new UnitService(store, permissions, audit, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    @Test
    void codeIsTrimmedAndUpperCasedAndNameSpacesTidied() {
        assertThat(UnitService.normaliseCode("  tab1 ")).isEqualTo("TAB1");
        assertThat(UnitService.tidyName("  Strip   of \t tablets ")).isEqualTo("Strip of tablets");
        assertThat(UnitService.values(new UnitChange(" ml", " Milli  litre ", true, false, 3)))
                .isEqualTo(new Values("ML", "Milli litre", true, false));
    }

    @Test
    void unchangedSaveWritesNothing() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(row(2)));

        var unit = as(() -> service.update(id, new UnitChange(" tab ", "Tablet  ", false, true, 2)));

        assertThat(unit.version()).isEqualTo(2);
        verify(store, never()).update(any(), any(), any(), any(), any());
        verify(audit, never()).record(any(AuditEvent.class));
        verify(permissions).require(ItemEditService.MANAGE);
    }

    @Test
    void staleVersionIsAConflict() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(row(2)));

        assertThatThrownBy(() -> as(() -> service.update(id, new UnitChange("TAB", "Tabs", false, true, 1))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        verify(store, never()).update(any(), any(), any(), any(), any());
    }

    @Test
    void unknownUnitIsNotFound() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> as(() -> service.update(id, new UnitChange("TAB", "Tablet", false, true, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("CATALOG_UNIT_NOT_FOUND"));
    }

    @Test
    void takenCodeIsCheckedBeforeTheName() {
        when(store.codeTaken(tenantId, "TAB", null)).thenReturn(true);
        when(store.nameTaken(tenantId, "Tablet", null)).thenReturn(true);

        assertThatThrownBy(() -> as(() -> service.create(new UnitChange("tab", "Tablet", false, true, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("CATALOG_UNIT_CODE_TAKEN"));
        verify(store, never()).insert(any(), any(), any(), any());
    }

    @Test
    void aRaceOnTheNameIndexIsANameConflict() {
        when(store.insert(eq(tenantId), any(), any(), any()))
                .thenThrow(new DuplicateKeyException("duplicate key value violates unique constraint \"ux_unit_tenant_name\""));

        assertThatThrownBy(() -> as(() -> service.create(new UnitChange("TAB", "Tablet", false, true, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("CATALOG_UNIT_NAME_TAKEN"));
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void aRaceOnTheCodeIndexIsACodeConflict() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(row(0)));
        doThrow(new DuplicateKeyException("duplicate key value violates unique constraint \"uq_unit_tenant_code\""))
                .when(store).update(eq(tenantId), eq(id), any(), any(), any());

        assertThatThrownBy(() -> as(() -> service.update(id, new UnitChange("BOX", "Tablet", false, true, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("CATALOG_UNIT_CODE_TAKEN"));
    }

    @Test
    void createAuditsTheNewValues() {
        when(store.insert(eq(tenantId), any(), eq(userId), eq(NOW))).thenReturn(id);
        when(store.find(tenantId, id, false)).thenReturn(Optional.of(row(0)));

        var unit = as(() -> service.create(new UnitChange("tab", "Tablet", false, true, 0)));

        assertThat(unit.code()).isEqualTo("TAB");
        verify(store).insert(tenantId, new Values("TAB", "Tablet", false, true), userId, NOW);
        verify(audit).record(any(AuditEvent.class));
    }

    private Row row(long version) {
        return new Row(id, new Values("TAB", "Tablet", false, true), NOW, version);
    }

    private <T> T as(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenantId, userId, work);
    }
}
