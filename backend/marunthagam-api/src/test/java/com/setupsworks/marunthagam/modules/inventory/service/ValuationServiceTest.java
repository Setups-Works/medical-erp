package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.ValuationGroup;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationStore.Group;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationStore.Totals;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** Valuation service without a database: permission, default date, no future date, cut-off, mapping, paging. */
class ValuationServiceTest {

    // 2026-12-04 23:00 UTC is already 2026-12-05 in India: "today" is the pharmacy's day.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T23:00:00Z"), ZoneOffset.UTC);

    private final ValuationStore store = mock(ValuationStore.class);
    private final StockStore stock = mock(StockStore.class);
    private final com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade settings = mock(com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final ValuationService service = new ValuationService(store, stock, permissions, settings, CLOCK);
    private final UUID tenant = UUID.randomUUID();

    @Test
    void defaultsToTodayInIndiaByBranchAndMapsTheGroups() {
        Instant cutoff = Instant.parse("2026-12-05T18:30:00Z");
        when(settings.option("stock.valuation_method")).thenReturn("FIFO");
        when(store.totals(tenant, cutoff, null, null, ValuationGroup.BRANCH))
                .thenReturn(new Totals(new BigDecimal("15"), new BigDecimal("123.4"), 3, 1, 1));
        when(store.groups(eq(tenant), eq(cutoff), any(), any(), eq(ValuationGroup.BRANCH), anyInt(), anyInt()))
                .thenReturn(List.of(new Group("k", "Main shop", new BigDecimal("15"), new BigDecimal("123.4"), 3, 1)));

        var page = TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.valuation(null, null, null, null, 0, 25));

        verify(permissions).require("inventory.valuation.view");
        assertThat(page.asOn()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(page.method()).isEqualTo("FIFO");
        assertThat(page.groupBy()).isEqualTo(ValuationGroup.BRANCH);
        assertThat(page.groups()).hasSize(1);
        assertThat(page.groups().get(0).value()).isEqualTo("123.4000");
        assertThat(page.groups().get(0).missingCostBatches()).isEqualTo(1);
        assertThat(page.totals().qty()).isEqualTo("15.0000");
        assertThat(page.totals().missingCostBatches()).isEqualTo(1);
        assertThat(page.totalItems()).isEqualTo(1);
    }

    @Test
    void aFutureDateIsRefusedBeforeAnyQuery() {
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.valuation(LocalDate.of(2026, 12, 6), null, ValuationGroup.MEDICINE, null, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("INVENTORY_AS_ON_DATE_INVALID");
                    assertThat(e.status().value()).isEqualTo(400);
                });
        verify(store, never()).totals(any(), any(), any(), any(), any());
    }

    @Test
    void aPageBeyondTheGroupsIsEmptyWithoutAQuery() {
        when(store.totals(eq(tenant), any(), any(), any(), any()))
                .thenReturn(new Totals(BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, 2));
        var page = TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.valuation(LocalDate.of(2026, 1, 1), null, ValuationGroup.MEDICINE, null, 7, 25));
        assertThat(page.groups()).isEmpty();
        verify(store, never()).groups(any(), any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void foreignBranchAndShortSearchAreRefused() {
        UUID branch = UUID.randomUUID();
        when(stock.branchExists(tenant, branch)).thenReturn(false);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.valuation(null, branch, null, null, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_BRANCH_NOT_FOUND"));
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.valuation(null, null, null, "x", 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_SEARCH_TOO_SHORT"));
    }
}
