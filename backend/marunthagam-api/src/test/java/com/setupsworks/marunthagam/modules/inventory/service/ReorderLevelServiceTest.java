package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore.Level;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore.LevelValues;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore.ItemHeader;
import com.setupsworks.marunthagam.modules.inventory.service.ReorderLevelService.LevelChange;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Reorder level rules without a database: permission, existence, validation, upsert versus If-Match, audit. */
class ReorderLevelServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final ReorderStore store = mock(ReorderStore.class);
    private final StockStore stock = mock(StockStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ReorderLevelService service = new ReorderLevelService(store, stock, permissions, audit, CLOCK);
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
    void savingChecksTheManagePermissionFirst() {
        known();
        when(store.find(tenant, branch, item, true)).thenReturn(Optional.empty());
        when(store.find(tenant, branch, item, false)).thenReturn(Optional.of(level("5", null, null, 0)));
        asUser(() -> service.save(item, branch, new LevelChange("5", null, null), null));
        verify(permissions).require("inventory.reorder.manage");
    }

    @Test
    void aNewLevelIsCreatedWithoutIfMatchAndAudited() {
        known();
        when(store.find(tenant, branch, item, true)).thenReturn(Optional.empty());
        when(store.find(tenant, branch, item, false)).thenReturn(Optional.of(level("5.0000", "50.0000", "20.0000", 0)));

        var saved = asUser(() -> service.save(item, branch, new LevelChange("5", "50", "20"), null));

        assertThat(saved.created()).isTrue();
        assertThat(saved.level().minQty()).isEqualTo("5.0000");
        ArgumentCaptor<LevelValues> v = ArgumentCaptor.forClass(LevelValues.class);
        verify(store).insert(eq(tenant), eq(branch), eq(item), v.capture(), any(), eq(CLOCK.instant()));
        assertThat(v.getValue().maxQty()).isEqualByComparingTo("50");
        ArgumentCaptor<AuditEvent> e = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(e.capture());
        assertThat(e.getValue().action()).isEqualTo(AuditAction.CREATE);
    }

    @Test
    void anExistingLevelNeedsIfMatchAndAStaleOneIsAConflict() {
        known();
        when(store.find(tenant, branch, item, true)).thenReturn(Optional.of(level("5", null, null, 3)));
        assertThatThrownBy(() -> asUser(() -> service.save(item, branch, new LevelChange("6", null, null), null)))
                .satisfies(t -> assertCode(t, 428, "COMMON_PRECONDITION_REQUIRED"));
        assertThatThrownBy(() -> asUser(() -> service.save(item, branch, new LevelChange("6", null, null), 2L)))
                .satisfies(t -> assertCode(t, 409, "COMMON_VERSION_CONFLICT"));
        verify(store, never()).update(any(), any(), any(), any(), any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void anIfMatchForALevelThatNoLongerExistsIsAConflict() {
        known();
        when(store.find(tenant, branch, item, true)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.save(item, branch, new LevelChange("6", null, null), 1L)))
                .satisfies(t -> assertCode(t, 409, "COMMON_VERSION_CONFLICT"));
        verify(store, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void changingAValueUpdatesAndAuditsOnlyTheDifference() {
        known();
        when(store.find(tenant, branch, item, true)).thenReturn(Optional.of(level("5.0000", "50.0000", null, 3)));
        when(store.find(tenant, branch, item, false)).thenReturn(Optional.of(level("8.0000", "50.0000", null, 4)));

        var saved = asUser(() -> service.save(item, branch, new LevelChange("8", "50", null), 3L));

        assertThat(saved.created()).isFalse();
        assertThat(saved.level().version()).isEqualTo(4);
        verify(store).update(eq(tenant), eq(branch), eq(item), any(), any(), any());
        ArgumentCaptor<AuditEvent> e = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(e.capture());
        assertThat(e.getValue().action()).isEqualTo(AuditAction.UPDATE);
        assertThat(e.getValue().before().toString()).contains("minQty=5.0000").doesNotContain("maxQty");
        assertThat(e.getValue().after().toString()).contains("minQty=8.0000").doesNotContain("maxQty");
    }

    @Test
    void sendingTheSameValuesChangesNothing() {
        known();
        when(store.find(tenant, branch, item, true)).thenReturn(Optional.of(level("5.0000", "50.0000", "20.0000", 3)));
        var saved = asUser(() -> service.save(item, branch, new LevelChange("5", "50.00", "20"), 3L));
        assertThat(saved.level().version()).isEqualTo(3);
        verify(store, never()).update(any(), any(), any(), any(), any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void theMaximumCannotBeBelowTheMinimumAndTheReorderQuantityMustBePositive() {
        known();
        assertThatThrownBy(() -> asUser(() -> service.save(item, branch, new LevelChange("10", "9.9999", null), null)))
                .satisfies(t -> assertCode(t, 422, "INVENTORY_REORDER_MAX_BELOW_MIN"));
        assertThatThrownBy(() -> asUser(() -> service.save(item, branch, new LevelChange("10", null, "0"), null)))
                .satisfies(t -> assertCode(t, 422, "INVENTORY_REORDER_QTY_INVALID"));
        verify(store, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aMalformedQuantityIsAValidationError() {
        known();
        for (String bad : new String[] { "-1", "abc", "1.00001", "" }) {
            assertThatThrownBy(() -> asUser(() -> service.save(item, branch, new LevelChange(bad, null, null), null)))
                    .satisfies(t -> assertCode(t, 400, "COMMON_VALIDATION_FAILED"));
        }
    }

    @Test
    void anUnknownMedicineOrBranchIsNotFound() {
        when(stock.item(tenant, item)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.save(item, branch, new LevelChange("1", null, null), null)))
                .satisfies(t -> assertCode(t, 404, "INVENTORY_ITEM_NOT_FOUND"));
        known();
        when(stock.branchExists(tenant, branch)).thenReturn(false);
        assertThatThrownBy(() -> asUser(() -> service.save(item, branch, new LevelChange("1", null, null), null)))
                .satisfies(t -> assertCode(t, 404, "INVENTORY_BRANCH_NOT_FOUND"));
    }

    @Test
    void removingNeedsTheLevelAndItsVersionAndIsAudited() {
        known();
        when(store.find(tenant, branch, item, true)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> {
            service.remove(item, branch, 0);
            return null;
        })).satisfies(t -> assertCode(t, 404, "INVENTORY_REORDER_LEVEL_NOT_FOUND"));

        when(store.find(tenant, branch, item, true)).thenReturn(Optional.of(level("5", null, null, 2)));
        assertThatThrownBy(() -> asUser(() -> {
            service.remove(item, branch, 1);
            return null;
        })).satisfies(t -> assertCode(t, 409, "COMMON_VERSION_CONFLICT"));
        verify(store, never()).delete(any(), any(), any());

        asUser(() -> {
            service.remove(item, branch, 2);
            return null;
        });
        verify(store).delete(tenant, branch, item);
        ArgumentCaptor<AuditEvent> e = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(e.capture());
        assertThat(e.getValue().action()).isEqualTo(AuditAction.DELETE);
        verify(permissions, org.mockito.Mockito.atLeastOnce()).require("inventory.reorder.manage");
    }

    @Test
    void listingAcceptsEitherPermissionAndDeniesNeither() {
        when(permissions.has("inventory.reorder.manage")).thenReturn(true);
        when(store.levels(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(new ReorderStore.Page<>(java.util.List.of(), 0));
        asUser(() -> service.list(null, null, 0, 25));
        verify(permissions, never()).require(any()); // allowed by the manage permission alone

        when(permissions.has("inventory.reorder.manage")).thenReturn(false);
        asUser(() -> service.list(null, null, 0, 25));
        verify(permissions).require("inventory.lowstock.view"); // neither: this answers the 403
    }
}
