package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryStore.Figures;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryStore.Range;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Service rules without a database: permission first, windows from configuration, search and branch checks. */
class ExpiryDashboardServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T20:00:00Z"), ZoneOffset.UTC); // 05 Dec in India

    private final ExpiryStore store = mock(ExpiryStore.class);
    private final StockStore stockStore = mock(StockStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final UUID tenant = UUID.randomUUID();

    private ExpiryDashboardService service(List<Integer> windows) {
        return new ExpiryDashboardService(store, stockStore, new InventoryLimitsProperties(windows, 100, 366, 30), permissions, CLOCK);
    }

    private void stubSummary(int windows) {
        List<Figures> figures = java.util.Collections.nCopies(windows, new Figures(0, BigDecimal.ZERO, BigDecimal.ZERO));
        when(store.summary(eq(tenant), any(), any(), any(), any()))
                .thenReturn(new ExpiryStore.Summary(new Figures(0, BigDecimal.ZERO, BigDecimal.ZERO), figures));
    }

    @Test
    void permissionIsCheckedFirstAndNothingIsReadWithoutIt() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require("inventory.stock.view");
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service(List.of(30, 60, 90)).get(null, null, null, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_PERMISSION_DENIED"));
        verify(store, never()).count(any(), any(), any(), any());
    }

    @Test
    void windowsComeFromConfigurationAndTodayIsTheIndianDay() {
        stubSummary(2);
        when(store.count(eq(tenant), any(), any(), any())).thenReturn(0L);
        var page = TenantContext.callAs(tenant, UUID.randomUUID(), () -> service(List.of(45, 15)).get(null, null, null, 0, 25));
        assertThat(page.windows()).containsExactly(15, 45); // sorted, sent to the UI
        assertThat(page.window()).isEqualTo("15"); // the smallest is the default
        assertThat(page.summary()).extracting(ExpiryDashboardService.ExpirySummary::window).containsExactly("15", "45", "EXPIRED");
        assertThat(page.actions()).extracting(ExpiryDashboardService.ExpiryAction::available).containsOnly(true);
        // 04 Dec 20:00 UTC is 05 Dec in Asia/Kolkata: window 15 ends on 20 Dec.
        verify(store).count(tenant, new Range(false, LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 20)), null, null);
        // 30 is not configured here, so it is refused.
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service(List.of(45, 15)).get("30", null, null, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("INVENTORY_EXPIRY_WINDOW_INVALID");
                    assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                });
    }

    @Test
    void expiredHasNoUpperDateAndSearchNeedsTwoCharacters() {
        stubSummary(3);
        when(store.count(eq(tenant), any(), any(), any())).thenReturn(0L);
        TenantContext.callAs(tenant, UUID.randomUUID(), () -> service(List.of(30, 60, 90)).get("EXPIRED", null, "  ", 0, 25));
        verify(store).count(tenant, new Range(true, LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 5)), null, null);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service(List.of(30, 60, 90)).get(null, null, "a", 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_SEARCH_TOO_SHORT"));
    }

    @Test
    void aBranchOfAnotherTenantIsNotFound() {
        UUID branch = UUID.randomUUID();
        when(stockStore.branchExists(tenant, branch)).thenReturn(false);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service(List.of(30, 60, 90)).get(null, branch, null, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("INVENTORY_BRANCH_NOT_FOUND");
                    assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
                });
        verify(store, never()).count(any(), any(), any(), any());
    }
}
