package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationRunResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationQueries;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** The nightly job: every tenant is checked as itself, one failing tenant does not stop the others, and it can be off. */
class ReconciliationJobTest {

    private final ReconciliationQueries store = mock(ReconciliationQueries.class);
    private final ReconciliationService service = mock(ReconciliationService.class);

    @Test
    void checksEachTenantAsThatTenantAndSurvivesOneFailing() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        when(store.activeTenantIds()).thenReturn(List.of(a, b, c));
        java.util.List<UUID> seen = new java.util.ArrayList<>();
        when(service.runScheduled()).thenAnswer(inv -> {
            UUID tenant = TenantContext.requireTenantId();
            seen.add(tenant);
            if (tenant.equals(b)) {
                throw new IllegalStateException("boom");
            }
            return tenant.equals(c) ? Optional.empty() : Optional.of(mock(ReconciliationRunResponse.class));
        });

        int checked = new ReconciliationJob(store, service, new ReconciliationProperties(true)).runAllTenants();

        assertThat(seen).containsExactly(a, b, c); // each as its own tenant, in order, none skipped after the failure
        assertThat(checked).isEqualTo(1); // b failed, c was skipped by the lock
    }

    @Test
    void whenDisabledTheScheduledEntryPointDoesNothing() {
        new ReconciliationJob(store, service, new ReconciliationProperties(false)).run();
        verify(store, never()).activeTenantIds();
        verify(service, never()).runScheduled();
    }

    @Test
    void whenEnabledTheScheduledEntryPointRunsAllTenants() {
        when(store.activeTenantIds()).thenReturn(List.of());
        new ReconciliationJob(store, service, new ReconciliationProperties(true)).run();
        verify(store).activeTenantIds();

    }
}
