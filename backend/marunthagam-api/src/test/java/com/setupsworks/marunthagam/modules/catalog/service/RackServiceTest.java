package com.setupsworks.marunthagam.modules.catalog.service;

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
import com.setupsworks.marunthagam.modules.catalog.repository.RackStore;
import com.setupsworks.marunthagam.modules.catalog.repository.RackStore.Values;
import com.setupsworks.marunthagam.modules.catalog.service.RackService.RackChange;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Rack rules without a database: tidy values, permissions first, the branch check, versions and unchanged saves. */
class RackServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final RackStore store = mock(RackStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final RackService service = new RackService(store, permissions, audit, CLOCK);
    private final UUID tenant = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    @Test
    void valuesAreTidied() {
        Values v = RackService.values(new RackChange(" a-01 ", "  Front   shelf ", "  ", true, 0));
        assertThat(v.code()).isEqualTo("A-01");
        assertThat(v.name()).isEqualTo("Front shelf");
        assertThat(v.note()).isNull();
        assertThat(RackService.values(new RackChange("x/1", "N", " Top   left ", false, 0)).note()).isEqualTo("Top left");
    }

    @Test
    void managingNeedsThePermissionBeforeAnythingIsRead() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(RackService.MANAGE);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.create(branch, new RackChange("A1", "Shelf", null, true, 0)))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.update(id, new RackChange("A1", "Shelf", null, true, 0)))).isInstanceOf(MarunthagamException.class);
        verify(store, never()).branchExists(any(), any());
        verify(store, never()).insert(any(), any(), any(), any(), any());
    }

    @Test
    void aBranchOfAnotherTenantIsNotFound() {
        when(store.branchExists(tenant, branch)).thenReturn(false);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.create(branch, new RackChange("A1", "Shelf", null, true, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.code()).isEqualTo("CATALOG_BRANCH_NOT_FOUND");
                });
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(), () -> service.list(branch, null, null, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("CATALOG_BRANCH_NOT_FOUND"));
        verify(store, never()).insert(any(), any(), any(), any(), any());
    }

    @Test
    void aTakenCodeIsAConflictAndWritesNothing() {
        when(store.branchExists(tenant, branch)).thenReturn(true);
        when(store.codeTaken(tenant, branch, "A1", null)).thenReturn(true);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.create(branch, new RackChange("a1", "Shelf", null, true, 0))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("CATALOG_RACK_CODE_TAKEN"));
        verify(store, never()).insert(any(), any(), any(), any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void staleVersionIsAConflictAndAnUnchangedSaveWritesAndAuditsNothing() {
        RackStore.Row row = new RackStore.Row(id, branch, "Main", new Values("A1", "Shelf", null, true), 0, Instant.now(), 2);
        when(store.find(tenant, id, true)).thenReturn(Optional.of(row));
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.update(id, new RackChange("A1", "Shelf", null, true, 1)))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        var same = TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.update(id, new RackChange(" a1 ", " Shelf ", "", true, 2)));
        assertThat(same.version()).isEqualTo(2);
        verify(store, never()).update(any(), any(), any(), any(), any());
        verify(audit, never()).record(any());
    }
}
