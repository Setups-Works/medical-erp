package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryStore;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryStore.Values;
import com.setupsworks.marunthagam.modules.inventory.service.BatchCategoryService.BatchCategoryChange;
import com.setupsworks.marunthagam.modules.inventory.service.BatchCategoryService.NewBatchCategory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Batch category rules without a database: permissions first, taken code / name, idempotent replay, versions and unchanged saves. */
class BatchCategoryServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-14T06:00:00Z"), ZoneOffset.UTC);

    private final BatchCategoryStore store = mock(BatchCategoryStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final BatchCategoryService service = new BatchCategoryService(store, permissions, audit, CLOCK);
    private final UUID tenant = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    private <T> T asTenant(java.util.function.Supplier<T> call) {
        return TenantContext.callAs(tenant, UUID.randomUUID(), call);
    }

    @Test
    void managingNeedsThePermissionBeforeAnythingIsRead() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(BatchCategoryService.MANAGE);
        assertThatThrownBy(() -> asTenant(() -> service.create(new NewBatchCategory("C1", "Cold", null), null)))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asTenant(() -> service.update(id, new BatchCategoryChange("Cold", null, true, 0))))
                .isInstanceOf(MarunthagamException.class);
        verify(store, never()).codeTaken(any(), any());
        verify(store, never()).insert(any(), any(), any(), any(), any());
    }

    @Test
    void aTakenCodeOrNameIsAConflictAndWritesNothing() {
        when(store.codeTaken(tenant, "C1")).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.create(new NewBatchCategory("c1", "Cold", null), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.code()).isEqualTo("INVENTORY_BATCH_CATEGORY_CODE_TAKEN");
                });
        when(store.codeTaken(tenant, "C2")).thenReturn(false);
        when(store.nameTaken(tenant, "coldchain", null)).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.create(new NewBatchCategory("c2", " Cold  Chain ", null), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_BATCH_CATEGORY_NAME_TAKEN"));
        verify(store, never()).insert(any(), any(), any(), any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void theSameKeyWithAnotherCategoryIsAMismatchAndWithTheSameOneAReplay() {
        UUID key = UUID.randomUUID();
        var row = new BatchCategoryStore.Row(id, new Values("C1", "Cold chain", null, true), Instant.now(), 0);
        when(store.findByIdempotencyKey(tenant, key)).thenReturn(Optional.of(row));
        var replay = asTenant(() -> service.create(new NewBatchCategory("c1", "COLD CHAIN", "ignored"), key));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.category().id()).isEqualTo(id);
        assertThatThrownBy(() -> asTenant(() -> service.create(new NewBatchCategory("C9", "Other", null), key)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(e.code()).isEqualTo("COMMON_IDEMPOTENCY_MISMATCH");
                });
        verify(store, never()).insert(any(), any(), any(), any(), any());
    }

    @Test
    void staleVersionIsAConflictAndAnUnchangedSaveWritesAndAuditsNothing() {
        var row = new BatchCategoryStore.Row(id, new Values("C1", "Cold chain", "Fridge", true), Instant.now(), 2);
        when(store.find(tenant, id, true)).thenReturn(Optional.of(row));
        assertThatThrownBy(() -> asTenant(() -> service.update(id, new BatchCategoryChange("Cold chain", "Fridge", true, 1))))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        var same = asTenant(() -> service.update(id, new BatchCategoryChange(" Cold  chain ", " Fridge ", true, 2)));
        assertThat(same.version()).isEqualTo(2);
        verify(store, never()).update(any(), any(), any(), any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void renamingToAnotherCategorysNameIsAConflict() {
        var row = new BatchCategoryStore.Row(id, new Values("C1", "Cold chain", null, true), Instant.now(), 0);
        when(store.find(tenant, id, true)).thenReturn(Optional.of(row));
        when(store.nameTaken(tenant, "highvalue", id)).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.update(id, new BatchCategoryChange("High value", null, true, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_BATCH_CATEGORY_NAME_TAKEN"));
        verify(store, never()).update(any(), any(), any(), any(), any());
    }

    @Test
    void anotherTenantsCategoryIsNotFound() {
        when(store.find(tenant, id, true)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asTenant(() -> service.update(id, new BatchCategoryChange("X", null, true, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.code()).isEqualTo("INVENTORY_BATCH_CATEGORY_NOT_FOUND");
                });
    }
}
