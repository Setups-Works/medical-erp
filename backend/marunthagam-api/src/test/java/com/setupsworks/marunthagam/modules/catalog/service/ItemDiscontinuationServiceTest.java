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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore.Candidate;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore.Detail;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore.Discontinuation;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore.Values;
import com.setupsworks.marunthagam.modules.catalog.service.ItemDiscontinuationService.Discontinue;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** ItemDiscontinuationService rules without a database: order of checks, unchanged saves, resume. */
class ItemDiscontinuationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T06:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    private final ItemStore store = mock(ItemStore.class);
    private final ItemQueries queries = mock(ItemQueries.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ItemDiscontinuationService service = new ItemDiscontinuationService(store, queries, permissions,
            audit, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final UUID replacementId = UUID.randomUUID();

    @Test
    void checksThePermissionFirst() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, null, 0)));
        when(store.find(tenantId, id, false)).thenReturn(Optional.of(detail(true, flag("Maker stopped", null), 1)));

        as(() -> service.discontinue(id, new Discontinue(TODAY, "Maker stopped", null, 0)));

        verify(permissions).require("catalog.item.discontinue");
    }

    @Test
    void flagsAndAuditsTheNewValues() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, null, 0)));
        when(store.find(tenantId, id, false)).thenReturn(Optional.of(detail(true, flag("Old reason", null), 1)));
        when(store.candidate(tenantId, replacementId)).thenReturn(Optional.of(new Candidate(replacementId, "Better", true, false)));

        as(() -> service.discontinue(id, new Discontinue(TODAY, "  Maker stopped ", replacementId, 0)));

        verify(store).setDiscontinuation(eq(tenantId), eq(id), eq(TODAY), eq("Maker stopped"), eq(replacementId), eq(userId), eq(NOW));
        verify(audit).record(any(AuditEvent.class));
    }

    @Test
    void staleVersionIsAConflictAndNothingIsWritten() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, null, 2)));

        assertThatThrownBy(() -> as(() -> service.discontinue(id, new Discontinue(TODAY, "Maker stopped", null, 1))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        verify(store, never()).setDiscontinuation(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void aFutureDateAndAnInactiveMedicineAreRefused() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, null, 0)));
        assertThatThrownBy(() -> as(() -> service.discontinue(id, new Discontinue(TODAY.plusDays(1), "Maker stopped", null, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("CATALOG_ITEM_DISCONTINUE_DATE_FUTURE"));

        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(false, null, 0)));
        assertThatThrownBy(() -> as(() -> service.discontinue(id, new Discontinue(TODAY, "Maker stopped", null, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("CATALOG_ITEM_DISCONTINUE_INACTIVE"));
        verify(store, never()).setDiscontinuation(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void anUnknownOrSelfReplacementIsRefused() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, null, 0)));
        when(store.candidate(tenantId, replacementId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> as(() -> service.discontinue(id, new Discontinue(TODAY, "Maker stopped", replacementId, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("CATALOG_ITEM_REPLACEMENT_INVALID"));
        assertThatThrownBy(() -> as(() -> service.discontinue(id, new Discontinue(TODAY, "Maker stopped", id, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("CATALOG_ITEM_REPLACEMENT_INVALID"));
    }

    @Test
    void savingTheSameValuesWritesNothingEvenIfTheReplacementWentInactiveSince() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, flag("Maker stopped", replacementId), 3)));

        var result = as(() -> service.discontinue(id, new Discontinue(TODAY, " Maker stopped ", replacementId, 3)));

        assertThat(result.version()).isEqualTo(3);
        verify(store, never()).candidate(any(), any());
        verify(store, never()).setDiscontinuation(any(), any(), any(), any(), any(), any(), any());
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void resumeClearsTheFlagAndAudits() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, flag("Maker stopped", null), 1)));
        when(store.find(tenantId, id, false)).thenReturn(Optional.of(detail(true, null, 2)));

        var result = as(() -> service.resume(id, 1));

        assertThat(result.discontinuedAt()).isNull();
        verify(store).clearDiscontinuation(eq(tenantId), eq(id), eq(userId), eq(NOW));
        verify(audit).record(any(AuditEvent.class));
    }

    @Test
    void resumeOnAMedicineInUseWritesNothing() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, null, 4)));

        var result = as(() -> service.resume(id, 4));

        assertThat(result.version()).isEqualTo(4);
        verify(store, never()).clearDiscontinuation(any(), any(), any(), any());
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void resumeNeedsTheCurrentVersion() {
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(detail(true, flag("Maker stopped", null), 5)));

        assertThatThrownBy(() -> as(() -> service.resume(id, 1)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
    }

    private Discontinuation flag(String reason, UUID replacement) {
        return new Discontinuation(TODAY, reason, replacement, replacement == null ? null : "Better");
    }

    private Detail detail(boolean active, Discontinuation flag, long version) {
        Values v = new Values(null, "Old Tablet", null, null, null, null, null, null, null, null, null, null, null,
                null, active, null);
        return new Detail(id, v, null, "MANUAL", flag, NOW, NOW, version, null, null, null, ItemStore.Groups.NONE);
    }

    private <T> T as(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenantId, userId, work);
    }
}
