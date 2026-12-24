package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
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
import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore.Detail;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore.Values;
import com.setupsworks.marunthagam.modules.catalog.service.ItemMergeService.MergeCommand;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.mockito.InOrder;

/** ItemMergeService rules without a database: order of checks, lock order, audit and event. */
class ItemMergeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");

    private final ItemStore store = mock(ItemStore.class);
    private final ItemQueries queries = mock(ItemQueries.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ItemMergeService service = new ItemMergeService(store, queries, permissions, audit, events,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID maker = UUID.randomUUID();
    private final UUID low = new UUID(1, 1);
    private final UUID high = new UUID(2, 2);

    ItemMergeServiceTest() {
        when(queries.schedules()).thenReturn(List.of());
    }

    @Test
    void mergesAndAuditsBothAndPublishesTheEvent() {
        given(low, "H", true, null, 4);
        given(high, "H", true, null, 7);

        var result = as(() -> service.merge(new MergeCommand(low, high, 4, 7)));

        assertThat(result.mergedId()).isEqualTo(high);
        verify(permissions).require("catalog.item.merge");
        verify(store).markMerged(tenantId, high, low, userId, NOW);
        verify(store).touch(tenantId, low, userId, NOW);
        verify(audit, org.mockito.Mockito.times(2)).record(any(AuditEvent.class));
        verify(events).publishEvent(new ItemsMerged(tenantId, low, high));
    }

    @Test
    void locksInIdOrderWhicheverWayRound() {
        given(low, "H", true, null, 0);
        given(high, "H", true, null, 0);

        as(() -> service.merge(new MergeCommand(high, low, 0, 0)));

        InOrder order = inOrder(store);
        order.verify(store).find(tenantId, low, true);
        order.verify(store).find(tenantId, high, true);
    }

    @Test
    void sameIdIsRefusedBeforeAnyLookup() {
        assertThatThrownBy(() -> as(() -> service.merge(new MergeCommand(low, low, 0, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("CATALOG_ITEM_MERGE_SAME"));
        verify(store, never()).find(any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void inactiveAlreadyMergedAndMissingAreRefused() {
        given(low, "H", true, null, 0);
        given(high, "H", false, null, 0);
        assertCode(new MergeCommand(low, high, 0, 0), "CATALOG_ITEM_MERGE_INACTIVE");

        given(high, "H", false, low, 0);
        assertCode(new MergeCommand(low, high, 0, 0), "CATALOG_ITEM_MERGE_ALREADY_MERGED");

        when(store.find(tenantId, high, true)).thenReturn(Optional.empty());
        assertCode(new MergeCommand(low, high, 0, 0), "CATALOG_ITEM_NOT_FOUND");
        verify(store, never()).markMerged(any(), any(), any(), any(), any());
    }

    @Test
    void staleVersionIsAConflictAndMismatchNamesTheFields() {
        given(low, "H", true, null, 1);
        given(high, "H", true, null, 1);
        assertCode(new MergeCommand(low, high, 0, 1), "COMMON_VERSION_CONFLICT");
        assertCode(new MergeCommand(low, high, 1, 0), "COMMON_VERSION_CONFLICT");

        given(high, "G", true, null, 1);
        assertThatThrownBy(() -> as(() -> service.merge(new MergeCommand(low, high, 1, 1))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("CATALOG_ITEM_MERGE_MISMATCH");
                    assertThat(e.getMessage()).contains("schedule");
                    assertThat(e.properties()).containsKey("errors");
                });
        verify(store, never()).markMerged(any(), any(), any(), any(), any());
        verify(audit, never()).record(any(AuditEvent.class));
        verify(events, never()).publishEvent(any(Object.class));
    }

    private void assertCode(MergeCommand c, String code) {
        assertThatThrownBy(() -> as(() -> service.merge(c)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    private void given(UUID id, String schedule, boolean active, UUID mergedInto, long version) {
        Values v = new Values(null, "Item " + id.getMostSignificantBits(), null, null, null, null, maker, "Tablet",
                null, null, null, schedule, null, null, active, null);
        when(store.find(tenantId, id, true)).thenReturn(Optional.of(new Detail(id, v, "Alpha", "MANUAL", null, NOW, NOW,
                version, mergedInto, null, mergedInto == null ? null : NOW, ItemStore.Groups.NONE)));
        when(store.find(tenantId, id, false)).thenReturn(Optional.of(new Detail(id, v, "Alpha", "MANUAL", null, NOW, NOW,
                version + 1, mergedInto, null, mergedInto == null ? null : NOW, ItemStore.Groups.NONE)));
    }

    private <T> T as(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenantId, userId, work);
    }
}
