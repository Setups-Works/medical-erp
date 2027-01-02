package com.setupsworks.marunthagam.modules.inventory.service;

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
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.ItemBranchSetting;
import com.setupsworks.marunthagam.modules.inventory.dto.request.ReorderLevelRequest;
import com.setupsworks.marunthagam.modules.inventory.mapper.ReorderLevelMapperImpl;
import com.setupsworks.marunthagam.modules.inventory.repository.ItemBranchSettingRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries.Level;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.ItemHeader;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Reorder level rules without a database: existence, validation, upsert versus If-Match, audit. */
class ReorderLevelServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final ItemBranchSettingRepository levels = mock(ItemBranchSettingRepository.class);
    private final ReorderLevelQueries store = mock(ReorderLevelQueries.class);
    private final StockQueries stock = mock(StockQueries.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ReorderLevelService service = new ReorderLevelService(levels, store, stock, audit, CLOCK, new ReorderLevelMapperImpl());
    private final UUID tenant = UUID.randomUUID();
    private final UUID item = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();

    private <T> T asUser(Callable<T> work) {
        return TenantContext.callAs(tenant, UUID.randomUUID(), () -> {
            try {
                return work.call();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private Level level(String min, String max, String reorder, long version) {
        return new Level(UUID.randomUUID(), item, "PCM", "Paracetamol", branch, "Main shop", new BigDecimal(min),
                max == null ? null : new BigDecimal(max), reorder == null ? null : new BigDecimal(reorder),
                CLOCK.instant(), version);
    }

    private ItemBranchSetting setting(String min, String max, String reorder) {
        return new ItemBranchSetting(tenant, branch, item, new BigDecimal(min), max == null ? null : new BigDecimal(max),
                reorder == null ? null : new BigDecimal(reorder), null, CLOCK.instant());
    }

    private void known() {
        when(stock.item(tenant, item)).thenReturn(Optional.of(new ItemHeader(item, "PCM", "Paracetamol")));
        when(stock.branchExists(tenant, branch)).thenReturn(true);
    }

    private static void assertCode(Throwable t, int status, String code) {
        assertThat(t).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(status);
        });
    }

    @Test
    void aNewLevelIsCreatedWithoutIfMatchAndAudited() {
        known();
        when(levels.findForUpdate(tenant, branch, item)).thenReturn(Optional.empty());
        when(store.find(tenant, branch, item)).thenReturn(Optional.of(level("5.0000", "50.0000", "20.0000", 0)));

        var saved = asUser(() -> service.save(item, new ReorderLevelRequest(branch, "5", "50", "20"), null));

        assertThat(saved.created()).isTrue();
        assertThat(saved.level().minQty()).isEqualTo("5.0000");
        ArgumentCaptor<ItemBranchSetting> v = ArgumentCaptor.forClass(ItemBranchSetting.class);
        verify(levels).save(v.capture());
        assertThat(v.getValue().getMaxQty()).isEqualByComparingTo("50");
        ArgumentCaptor<AuditEvent> e = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(e.capture());
        assertThat(e.getValue().action()).isEqualTo(AuditAction.CREATE);
    }

    @Test
    void anExistingLevelNeedsIfMatchAndAStaleOneIsAConflict() {
        known();
        ItemBranchSetting current = setting("5", null, null);
        when(levels.findForUpdate(tenant, branch, item)).thenReturn(Optional.of(current));
        assertThatThrownBy(() -> asUser(() -> service.save(item, new ReorderLevelRequest(branch, "6", null, null), null)))
                .satisfies(t -> assertCode(t, 428, "COMMON_PRECONDITION_REQUIRED"));
        assertThatThrownBy(() -> asUser(() -> service.save(item, new ReorderLevelRequest(branch, "6", null, null), 2L)))
                .satisfies(t -> assertCode(t, 409, "COMMON_VERSION_CONFLICT"));
        assertThat(current.getMinQty()).isEqualByComparingTo("5");
        verify(audit, never()).record(any());
    }

    @Test
    void anIfMatchForALevelThatNoLongerExistsIsAConflict() {
        known();
        when(levels.findForUpdate(tenant, branch, item)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.save(item, new ReorderLevelRequest(branch, "6", null, null), 1L)))
                .satisfies(t -> assertCode(t, 409, "COMMON_VERSION_CONFLICT"));
        verify(levels, never()).save(any());
    }

    @Test
    void changingAValueUpdatesAndAuditsOnlyTheDifference() {
        known();
        ItemBranchSetting current = setting("5.0000", "50.0000", null);
        when(levels.findForUpdate(tenant, branch, item)).thenReturn(Optional.of(current));
        when(store.find(tenant, branch, item)).thenReturn(Optional.of(level("8.0000", "50.0000", null, 4)));

        var saved = asUser(() -> service.save(item, new ReorderLevelRequest(branch, "8", "50", null), 0L));

        assertThat(saved.created()).isFalse();
        assertThat(saved.level().version()).isEqualTo(4);
        assertThat(current.getMinQty()).isEqualByComparingTo("8");
        ArgumentCaptor<AuditEvent> e = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(e.capture());
        assertThat(e.getValue().action()).isEqualTo(AuditAction.UPDATE);
        assertThat(e.getValue().before().toString()).contains("minQty=5.0000").doesNotContain("maxQty");
        assertThat(e.getValue().after().toString()).contains("minQty=8.0000").doesNotContain("maxQty");
    }

    @Test
    void sendingTheSameValuesChangesNothing() {
        known();
        when(levels.findForUpdate(tenant, branch, item)).thenReturn(Optional.of(setting("5.0000", "50.0000", "20.0000")));
        when(store.find(tenant, branch, item)).thenReturn(Optional.of(level("5.0000", "50.0000", "20.0000", 3)));
        var saved = asUser(() -> service.save(item, new ReorderLevelRequest(branch, "5", "50.00", "20"), 0L));
        assertThat(saved.level().version()).isEqualTo(3);
        verify(audit, never()).record(any());
    }

    @Test
    void theMaximumCannotBeBelowTheMinimumAndTheReorderQuantityMustBePositive() {
        known();
        assertThatThrownBy(() -> asUser(() -> service.save(item, new ReorderLevelRequest(branch, "10", "9.9999", null), null)))
                .satisfies(t -> assertCode(t, 422, "INVENTORY_REORDER_MAX_BELOW_MIN"));
        assertThatThrownBy(() -> asUser(() -> service.save(item, new ReorderLevelRequest(branch, "10", null, "0"), null)))
                .satisfies(t -> assertCode(t, 422, "INVENTORY_REORDER_QTY_INVALID"));
        verify(levels, never()).save(any());
    }

    @Test
    void aMalformedQuantityIsAValidationError() {
        known();
        for (String bad : new String[] { "-1", "abc", "1.00001", "" }) {
            assertThatThrownBy(() -> asUser(() -> service.save(item, new ReorderLevelRequest(branch, bad, null, null), null)))
                    .satisfies(t -> assertCode(t, 400, "COMMON_VALIDATION_FAILED"));
        }
    }

    @Test
    void anUnknownMedicineOrBranchIsNotFound() {
        when(stock.item(tenant, item)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.save(item, new ReorderLevelRequest(branch, "1", null, null), null)))
                .satisfies(t -> assertCode(t, 404, "INVENTORY_ITEM_NOT_FOUND"));
        known();
        when(stock.branchExists(tenant, branch)).thenReturn(false);
        assertThatThrownBy(() -> asUser(() -> service.save(item, new ReorderLevelRequest(branch, "1", null, null), null)))
                .satisfies(t -> assertCode(t, 404, "INVENTORY_BRANCH_NOT_FOUND"));
    }

    @Test
    void removingNeedsTheLevelAndItsVersionAndIsAudited() {
        known();
        when(levels.findForUpdate(tenant, branch, item)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> {
            service.remove(item, branch, 0);
            return null;
        })).satisfies(t -> assertCode(t, 404, "INVENTORY_REORDER_LEVEL_NOT_FOUND"));

        when(levels.findForUpdate(tenant, branch, item)).thenReturn(Optional.of(setting("5", null, null)));
        when(store.find(tenant, branch, item)).thenReturn(Optional.of(level("5", null, null, 0)));
        assertThatThrownBy(() -> asUser(() -> {
            service.remove(item, branch, 1);
            return null;
        })).satisfies(t -> assertCode(t, 409, "COMMON_VERSION_CONFLICT"));
        verify(levels, never()).delete(any());

        asUser(() -> {
            service.remove(item, branch, 0);
            return null;
        });
        verify(levels).delete(any());
        ArgumentCaptor<AuditEvent> e = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(e.capture());
        assertThat(e.getValue().action()).isEqualTo(AuditAction.DELETE);
    }
}
