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
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemGroups;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemProductFields;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.dto.request.MergeItemsRequest;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/** ItemMergeService rules without a database: order of checks, lock order, audit and event. */
class ItemMergeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");

    private final ItemRepository items = mock(ItemRepository.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ItemMergeService service = new ItemMergeService(items, mock(DrugScheduleList.class),
            Mappers.getMapper(ItemMapper.class), audit, events, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final Manufacturer alpha = mock(Manufacturer.class);
    private final UUID low = new UUID(1, 1);
    private final UUID high = new UUID(2, 2);

    @Test
    void mergesAndAuditsBothAndPublishesTheEvent() {
        Item keep = given(low, "H", true, null, 4);
        Item merged = given(high, "H", true, null, 7);

        var result = as(() -> service.merge(new MergeItemsRequest(low, high, 4L, 7L)));

        assertThat(result.mergedId()).isEqualTo(high);
        assertThat(merged.isActive()).isFalse();
        assertThat(merged.getMergedIntoId()).isEqualTo(low);
        assertThat(merged.getMergedAt()).isEqualTo(NOW);
        verify(items).saveAllAndFlush(List.of(merged, keep));
        verify(audit, org.mockito.Mockito.times(2)).record(any(AuditEvent.class));
        verify(events).publishEvent(new ItemsMerged(tenantId, low, high));
    }

    @Test
    void locksInIdOrderWhicheverWayRound() {
        given(low, "H", true, null, 0);
        given(high, "H", true, null, 0);

        as(() -> service.merge(new MergeItemsRequest(high, low, 0L, 0L)));

        InOrder order = inOrder(items);
        order.verify(items).findForUpdate(tenantId, low);
        order.verify(items).findForUpdate(tenantId, high);
    }

    @Test
    void sameIdIsRefusedBeforeAnyLookup() {
        assertThatThrownBy(() -> as(() -> service.merge(new MergeItemsRequest(low, low, 0L, 0L))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("CATALOG_ITEM_MERGE_SAME"));
        verify(items, never()).findForUpdate(any(), any());
    }

    @Test
    void inactiveAlreadyMergedAndMissingAreRefused() {
        given(low, "H", true, null, 0);
        given(high, "H", false, null, 0);
        assertCode(new MergeItemsRequest(low, high, 0L, 0L), "CATALOG_ITEM_MERGE_INACTIVE");

        given(high, "H", false, low, 0);
        assertCode(new MergeItemsRequest(low, high, 0L, 0L), "CATALOG_ITEM_MERGE_ALREADY_MERGED");

        when(items.findForUpdate(tenantId, high)).thenReturn(Optional.empty());
        assertCode(new MergeItemsRequest(low, high, 0L, 0L), "CATALOG_ITEM_NOT_FOUND");
        verify(items, never()).saveAllAndFlush(any());
    }

    @Test
    void staleVersionIsAConflictAndMismatchNamesTheFields() {
        given(low, "H", true, null, 1);
        given(high, "H", true, null, 1);
        assertCode(new MergeItemsRequest(low, high, 0L, 1L), "COMMON_VERSION_CONFLICT");
        assertCode(new MergeItemsRequest(low, high, 1L, 0L), "COMMON_VERSION_CONFLICT");

        given(high, "G", true, null, 1);
        assertThatThrownBy(() -> as(() -> service.merge(new MergeItemsRequest(low, high, 1L, 1L))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("CATALOG_ITEM_MERGE_MISMATCH");
                    assertThat(e.getMessage()).contains("schedule");
                    assertThat(e.properties()).containsKey("errors");
                });
        verify(items, never()).saveAllAndFlush(any());
        verify(audit, never()).record(any(AuditEvent.class));
        verify(events, never()).publishEvent(any(Object.class));
    }

    private void assertCode(MergeItemsRequest c, String code) {
        assertThatThrownBy(() -> as(() -> service.merge(c)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    private Item given(UUID id, String schedule, boolean active, UUID mergedInto, long version) {
        Item item = item(tenantId, id, new ItemDetails(null, "Item " + id.getMostSignificantBits(), null, null, null,
                null, alpha, "Tablet", null, null, null, schedule, null, null, active, null), version);
        ReflectionTestUtils.setField(item, "mergedIntoId", mergedInto);
        when(items.findForUpdate(tenantId, id)).thenReturn(Optional.of(item));
        return item;
    }
    private static Item item(UUID tenantId, UUID id, ItemDetails details, long version) {
        Item item = new Item(tenantId, details, ItemGroups.NONE, ItemProductFields.DEFAULT, null, NOW);
        ReflectionTestUtils.setField(item, "id", id);
        ReflectionTestUtils.setField(item, "version", version);
        return item;
    }
    private <T> T as(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenantId, userId, work);
    }
}
