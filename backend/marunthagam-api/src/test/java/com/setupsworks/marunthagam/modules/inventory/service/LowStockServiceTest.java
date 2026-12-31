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
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.LowStockState;
import com.setupsworks.marunthagam.modules.inventory.domain.LowStockView;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore.LowRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** Low stock service without a database: permission, filters, state and suggested quantity mapping, paging. */
class LowStockServiceTest {

    private final ReorderStore store = mock(ReorderStore.class);
    private final StockStore stock = mock(StockStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final LowStockService service = new LowStockService(store, stock, permissions);
    private final UUID tenant = UUID.randomUUID();

    private static LowRow row(String onHand, String min, String max, String reorder) {
        return new LowRow(UUID.randomUUID(), "PCM", "Paracetamol", UUID.randomUUID(), "Main shop",
                new BigDecimal(onHand), new BigDecimal(min), max == null ? null : new BigDecimal(max),
                reorder == null ? null : new BigDecimal(reorder));
    }

    @Test
    void mapsStateSuggestionAndTextQuantities() {
        when(store.counts(tenant, null, null)).thenReturn(new ReorderStore.Counts(1, 1, 3));
        when(store.countRows(tenant, null, null, LowStockView.LOW)).thenReturn(2L);
        when(store.rows(eq(tenant), any(), any(), eq(LowStockView.LOW), anyInt(), anyInt())).thenReturn(List.of(
                row("0", "10", "40", null), row("4", "10", null, "25")));

        var page = TenantContext.callAs(tenant, UUID.randomUUID(), () -> service.list(null, null, LowStockView.LOW, 0, 25));

        verify(permissions).require("inventory.lowstock.view");
        assertThat(page.items()).extracting(l -> l.state()).containsExactly(LowStockState.OUT, LowStockState.LOW);
        assertThat(page.items().get(0).onHandQty()).isEqualTo("0.0000");
        assertThat(page.items().get(0).suggestedOrderQty()).isEqualTo("40.0000"); // maximum - on hand
        assertThat(page.items().get(0).reorderQty()).isNull();
        assertThat(page.items().get(1).suggestedOrderQty()).isEqualTo("25.0000"); // no maximum: the fixed quantity
        assertThat(page.summary().lowCount()).isEqualTo(1);
        assertThat(page.summary().outCount()).isEqualTo(1);
        assertThat(page.summary().levelsSetCount()).isEqualTo(3);
        assertThat(page.totalItems()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(1);
    }

    @Test
    void aPagePastTheEndIsEmptyWithoutAQuery() {
        when(store.counts(tenant, null, null)).thenReturn(new ReorderStore.Counts(0, 0, 0));
        when(store.countRows(tenant, null, null, LowStockView.ALL)).thenReturn(2L);
        var page = TenantContext.callAs(tenant, UUID.randomUUID(), () -> service.list(null, null, LowStockView.ALL, 9, 25));
        assertThat(page.items()).isEmpty();
        verify(store, never()).rows(any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void searchTooShortAndForeignBranchAreRefused() {
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.list("a", null, LowStockView.LOW, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_SEARCH_TOO_SHORT"));
        UUID branch = UUID.randomUUID();
        when(stock.branchExists(tenant, branch)).thenReturn(false);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.list(null, branch, LowStockView.LOW, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_BRANCH_NOT_FOUND"));
    }
}
