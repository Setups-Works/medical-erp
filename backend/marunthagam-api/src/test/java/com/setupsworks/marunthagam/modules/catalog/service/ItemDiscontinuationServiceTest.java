package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemGroups;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemProductFields;
import com.setupsworks.marunthagam.modules.catalog.dto.request.DiscontinueItemRequest;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

/** ItemDiscontinuationService rules without a database: order of checks, unchanged saves, resume. */
class ItemDiscontinuationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T06:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    private final ItemRepository items = mock(ItemRepository.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ItemDiscontinuationService service = new ItemDiscontinuationService(items,
            mock(DrugScheduleList.class), Mappers.getMapper(ItemMapper.class), audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final UUID replacementId = UUID.randomUUID();

    @Test
    void flagsAndAuditsTheNewValues() {
        Item medicine = given(true, 0);
        Item better = item(tenantId, replacementId, details("Better", true), 0);
        when(items.findByTenantIdAndId(tenantId, replacementId)).thenReturn(Optional.of(better));

        as(() -> service.discontinue(id, new DiscontinueItemRequest(TODAY, "  Maker stopped ", replacementId), 0));

        assertThat(medicine.getDiscontinuedAt()).isEqualTo(TODAY);
        assertThat(medicine.getDiscontinuedReason()).isEqualTo("Maker stopped");
        assertThat(medicine.getReplacement()).isSameAs(better);
        verify(items).saveAndFlush(medicine);
        verify(audit).record(any(AuditEvent.class));
    }

    @Test
    void staleVersionIsAConflictAndNothingIsWritten() {
        given(true, 2);

        assertCode(new DiscontinueItemRequest(TODAY, "Maker stopped", null), 1, "COMMON_VERSION_CONFLICT");
        verify(items, never()).saveAndFlush(any());
    }

    @Test
    void aFutureDateAndAnInactiveMedicineAreRefused() {
        given(true, 0);
        assertCode(new DiscontinueItemRequest(TODAY.plusDays(1), "Maker stopped", null), 0,
                "CATALOG_ITEM_DISCONTINUE_DATE_FUTURE");

        given(false, 0);
        assertCode(new DiscontinueItemRequest(TODAY, "Maker stopped", null), 0, "CATALOG_ITEM_DISCONTINUE_INACTIVE");
        verify(items, never()).saveAndFlush(any());
    }

    @Test
    void anUnknownOrSelfReplacementIsRefused() {
        Item medicine = given(true, 0);
        when(items.findByTenantIdAndId(tenantId, replacementId)).thenReturn(Optional.empty());
        when(items.findByTenantIdAndId(tenantId, id)).thenReturn(Optional.of(medicine));

        assertCode(new DiscontinueItemRequest(TODAY, "Maker stopped", replacementId), 0,
                "CATALOG_ITEM_REPLACEMENT_INVALID");
        assertCode(new DiscontinueItemRequest(TODAY, "Maker stopped", id), 0, "CATALOG_ITEM_REPLACEMENT_INVALID");
        verify(items, never()).saveAndFlush(any());
    }

    @Test
    void savingTheSameValuesWritesNothingEvenIfTheReplacementWentInactiveSince() {
        Item medicine = given(true, 3);
        medicine.discontinue(TODAY, "Maker stopped", item(tenantId, replacementId, details("Better", false), 0), null,
                NOW);

        var result = as(() -> service.discontinue(id,
                new DiscontinueItemRequest(TODAY, " Maker stopped ", replacementId), 3));

        assertThat(result.version()).isEqualTo(3);
        verify(items, never()).findByTenantIdAndId(any(), any());
        verify(items, never()).saveAndFlush(any());
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void resumeClearsTheFlagAndAudits() {
        Item medicine = given(true, 1);
        medicine.discontinue(TODAY, "Maker stopped", null, null, NOW);

        var result = as(() -> service.resume(id, 1));

        assertThat(result.discontinuedAt()).isNull();
        assertThat(medicine.isDiscontinued()).isFalse();
        verify(items).saveAndFlush(medicine);
        verify(audit).record(any(AuditEvent.class));
    }

    @Test
    void resumeOnAMedicineInUseWritesNothing() {
        given(true, 4);

        var result = as(() -> service.resume(id, 4));

        assertThat(result.version()).isEqualTo(4);
        verify(items, never()).saveAndFlush(any());
        verify(audit, never()).record(any(AuditEvent.class));
    }

    @Test
    void resumeNeedsTheCurrentVersion() {
        given(true, 5).discontinue(TODAY, "Maker stopped", null, null, NOW);

        assertThatThrownBy(() -> as(() -> service.resume(id, 1)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
    }

    private void assertCode(DiscontinueItemRequest request, long version, String code) {
        assertThatThrownBy(() -> as(() -> service.discontinue(id, request, version)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    private Item given(boolean active, long version) {
        Item medicine = item(tenantId, id, details("Old Tablet", active), version);
        when(items.findForUpdate(tenantId, id)).thenReturn(Optional.of(medicine));
        return medicine;
    }

    private static ItemDetails details(String name, boolean active) {
        return new ItemDetails(null, name, null, null, null, null, null, null, null, null, null, null, null, null,
                active, null);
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
