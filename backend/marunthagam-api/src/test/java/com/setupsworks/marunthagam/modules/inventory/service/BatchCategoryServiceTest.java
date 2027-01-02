package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategory;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchCategoryCreateRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchCategoryUpdateRequest;
import com.setupsworks.marunthagam.modules.inventory.mapper.BatchCategoryMapperImpl;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Batch category rules without a database: taken code / name, idempotent replay, versions and unchanged saves. */
class BatchCategoryServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-14T06:00:00Z"), ZoneOffset.UTC);

    private final BatchCategoryRepository categories = mock(BatchCategoryRepository.class);
    private final BatchCategoryQueries store = mock(BatchCategoryQueries.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final BatchCategoryService service = new BatchCategoryService(categories, store, audit, CLOCK, new BatchCategoryMapperImpl());
    private final UUID tenant = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    private <T> T asTenant(java.util.function.Supplier<T> call) {
        return TenantContext.callAs(tenant, UUID.randomUUID(), call);
    }

    private BatchCategory category(String code, String name, String description) {
        return new BatchCategory(tenant, code, name, description, null, null, CLOCK.instant());
    }

    @Test
    void aTakenCodeOrNameIsAConflictAndWritesNothing() {
        when(categories.existsByTenantIdAndCode(tenant, "C1")).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.create(new BatchCategoryCreateRequest("c1", "Cold", null), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.code()).isEqualTo("INVENTORY_BATCH_CATEGORY_CODE_TAKEN");
                });
        when(categories.existsByTenantIdAndCode(tenant, "C2")).thenReturn(false);
        when(store.nameTaken(tenant, "coldchain", null)).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.create(new BatchCategoryCreateRequest("c2", " Cold  Chain ", null), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_BATCH_CATEGORY_NAME_TAKEN"));
        verify(categories, never()).saveAndFlush(any());
        verify(audit, never()).record(any());
    }

    @Test
    void theSameKeyWithAnotherCategoryIsAMismatchAndWithTheSameOneAReplay() {
        UUID key = UUID.randomUUID();
        var row = category("C1", "Cold chain", null);
        when(categories.findByTenantIdAndIdempotencyKey(tenant, key)).thenReturn(Optional.of(row));
        var replay = asTenant(() -> service.create(new BatchCategoryCreateRequest("c1", "COLD CHAIN", "ignored"), key));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.category().id()).isEqualTo(row.getId());
        assertThatThrownBy(() -> asTenant(() -> service.create(new BatchCategoryCreateRequest("C9", "Other", null), key)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(e.code()).isEqualTo("COMMON_IDEMPOTENCY_MISMATCH");
                });
        verify(categories, never()).saveAndFlush(any());
    }

    @Test
    void staleVersionIsAConflictAndAnUnchangedSaveWritesAndAuditsNothing() {
        var row = category("C1", "Cold chain", "Fridge");
        when(categories.findForUpdate(tenant, id)).thenReturn(Optional.of(row));
        assertThatThrownBy(() -> asTenant(() -> service.update(id, new BatchCategoryUpdateRequest("Cold chain", "Fridge", true), 1)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        var same = asTenant(() -> service.update(id, new BatchCategoryUpdateRequest(" Cold  chain ", " Fridge ", true), 0));
        assertThat(same.version()).isZero();
        verify(categories, never()).saveAndFlush(any());
        verify(audit, never()).record(any());
    }

    @Test
    void renamingToAnotherCategorysNameIsAConflict() {
        var row = category("C1", "Cold chain", null);
        when(categories.findForUpdate(tenant, id)).thenReturn(Optional.of(row));
        when(store.nameTaken(tenant, "highvalue", id)).thenReturn(true);
        assertThatThrownBy(() -> asTenant(() -> service.update(id, new BatchCategoryUpdateRequest("High value", null, true), 0)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_BATCH_CATEGORY_NAME_TAKEN"));
        verify(categories, never()).saveAndFlush(any());
    }

    @Test
    void anotherTenantsCategoryIsNotFound() {
        when(categories.findForUpdate(tenant, id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asTenant(() -> service.update(id, new BatchCategoryUpdateRequest("X", null, true), 0)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.code()).isEqualTo("INVENTORY_BATCH_CATEGORY_NOT_FOUND");
                });
    }
}
