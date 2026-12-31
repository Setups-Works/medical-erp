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
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;
import com.setupsworks.marunthagam.modules.inventory.domain.StockView;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** Service rules without a database: permission first, search and branch checks, paging, value and expiry mapping. */
class StockServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final StockStore store = mock(StockStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final StockService service = new StockService(store, new InventoryProperties(90), permissions, CLOCK);
    private final UUID tenant = UUID.randomUUID();

    @Test
    void everyReadChecksThePermissionFirst() {
        UUID item = UUID.randomUUID();
        TenantContext.callAs(tenant, UUID.randomUUID(), () -> {
            when(store.item(tenant, item)).thenReturn(Optional.of(new StockStore.ItemHeader(item, null, "Paracetamol")));
            when(store.totals(eq(tenant), any(), any(), any(), any(), any()))
                    .thenReturn(new StockStore.Totals(BigDecimal.ZERO, BigDecimal.ZERO, 0));
            service.list(null, null, StockView.ALL, 0, 25);
            service.batches(item, null, false);
            service.movements(item, null, 0, 25);
            return null;
        });
        verify(permissions, org.mockito.Mockito.times(3)).require("inventory.stock.view");
    }

    @Test
    void searchNeedsTwoCharactersAndReadsNothingOtherwise() {
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.list("a", null, StockView.ALL, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_SEARCH_TOO_SHORT"));
        verify(store, never()).totals(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aBranchOfAnotherTenantIsNotFound() {
        UUID branch = UUID.randomUUID();
        when(store.branchExists(tenant, branch)).thenReturn(false);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.list(null, branch, StockView.ALL, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_BRANCH_NOT_FOUND"));
    }

    @Test
    void unknownItemIsNotFound() {
        UUID item = UUID.randomUUID();
        when(store.item(tenant, item)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(), () -> service.batches(item, null, false)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_ITEM_NOT_FOUND"));
    }

    @Test
    void aPagePastTheEndIsEmptyWithoutAQuery() {
        when(store.totals(eq(tenant), any(), any(), any(), any(), any()))
                .thenReturn(new StockStore.Totals(new BigDecimal("12.5"), new BigDecimal("3"), 2));
        var page = TenantContext.callAs(tenant, UUID.randomUUID(), () -> service.list(null, null, StockView.ALL, 5, 25));
        assertThat(page.items()).isEmpty();
        assertThat(page.totalItems()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(1);
        assertThat(page.totals().totalValue()).isEqualTo("12.5000");
        assertThat(page.totals().totalQty()).isEqualTo("3.0000");
        verify(store, never()).page(any(), any(), any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void batchGetsValueDaysAndExpiryState() {
        UUID item = UUID.randomUUID();
        when(store.item(tenant, item)).thenReturn(Optional.of(new StockStore.ItemHeader(item, "P1", "Paracetamol")));
        LocalDate today = LocalDate.of(2026, 12, 4);
        when(store.batches(tenant, item, null, false)).thenReturn(List.of(
                batch("A", today.minusDays(2), "10", "2", "3"),
                batch("B", today.plusDays(90), "5", null, "4.5"),
                batch("C", today.plusDays(91), "1", null, null)));

        var result = TenantContext.callAs(tenant, UUID.randomUUID(), () -> service.batches(item, null, false));

        assertThat(result.item().code()).isEqualTo("P1");
        assertThat(result.batches()).extracting(b -> b.expiryState()).containsExactly(ExpiryState.EXPIRED,
                ExpiryState.NEAR_EXPIRY, ExpiryState.OK);
        assertThat(result.batches()).extracting(b -> b.daysToExpiry()).containsExactly(-2L, 90L, 91L);
        // landed cost wins over purchase rate; purchase rate is the fallback; no cost = no value
        assertThat(result.batches()).extracting(b -> b.value()).containsExactly("20.0000", "22.5000", null);
    }

    @Test
    void batchListChecksPermissionSearchAndBranchBeforeReading() {
        UUID branch = UUID.randomUUID();
        when(store.branchExists(tenant, branch)).thenReturn(false);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.batchList("x", null, StockView.ALL, null, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_SEARCH_TOO_SHORT"));
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.batchList(null, branch, StockView.ALL, BatchStatus.ACTIVE, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("INVENTORY_BRANCH_NOT_FOUND"));
        verify(permissions, org.mockito.Mockito.times(2)).require("inventory.stock.view");
        verify(store, never()).batchTotals(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void batchListMapsValueAndExpiryAndSkipsAPagePastTheEnd() {
        LocalDate today = LocalDate.of(2026, 12, 4);
        when(store.batchTotals(eq(tenant), any(), any(), any(), any(), any(), any()))
                .thenReturn(new StockStore.BatchTotals(new BigDecimal("20"), new BigDecimal("11"), 2));
        when(store.batchPage(eq(tenant), any(), eq("para"), eq(StockView.IN_STOCK), eq(BatchStatus.ACTIVE), eq(today),
                eq(today.plusDays(90)), eq(0), eq(25))).thenReturn(List.of(
                        batchStock("A", today.minusDays(1), "10", "2", null),
                        batchStock("B", today.plusDays(200), "1", null, null)));

        var page = TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.batchList("  para ", null, StockView.IN_STOCK, BatchStatus.ACTIVE, 0, 25));

        assertThat(page.items()).extracting(b -> b.expiryState()).containsExactly(ExpiryState.EXPIRED, ExpiryState.OK);
        assertThat(page.items()).extracting(b -> b.value()).containsExactly("20.0000", null);
        assertThat(page.items().get(0).qty()).isEqualTo("10.0000");
        assertThat(page.items().get(0).itemName()).isEqualTo("Paracetamol");
        assertThat(page.totals().batchCount()).isEqualTo(2);
        assertThat(page.totals().totalValue()).isEqualTo("20.0000");

        var past = TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.batchList(null, null, StockView.ALL, null, 3, 25));
        assertThat(past.items()).isEmpty();
        assertThat(past.totalPages()).isEqualTo(1);
    }

    private static StockStore.BatchStockRow batchStock(String no, LocalDate expiry, String qty, String landed,
            String purchase) {
        return new StockStore.BatchStockRow(UUID.randomUUID(), UUID.randomUUID(), "P1", "Paracetamol",
                UUID.randomUUID(), "Main", no, null, expiry, new BigDecimal("12"), null,
                purchase == null ? null : new BigDecimal(purchase), landed == null ? null : new BigDecimal(landed),
                new BigDecimal(qty), "ACTIVE");
    }

    private static StockStore.BatchRow batch(String no, LocalDate expiry, String qty, String landed, String purchase) {
        return new StockStore.BatchRow(UUID.randomUUID(), UUID.randomUUID(), "Main", no, null, expiry,
                new BigDecimal("12"), null, purchase == null ? null : new BigDecimal(purchase),
                landed == null ? null : new BigDecimal(landed), new BigDecimal(qty), "ACTIVE");
    }

    @Test
    void theBatchPickerNeedsEitherTheStockViewOrTheAdjustmentCreatePermission() {
        when(permissions.has("inventory.stock.view")).thenReturn(false);
        when(permissions.has("inventory.adjustment.create")).thenReturn(true);
        when(store.countPickable(any(), any(), any(), any())).thenReturn(0L);
        assertThat(TenantContext.callAs(tenant, UUID.randomUUID(), () -> service.pickBatches(null, null, false, 0, 25)).items()).isEmpty();
        verify(permissions, never()).require(any());

        when(permissions.has("inventory.adjustment.create")).thenReturn(false);
        org.mockito.Mockito.doThrow(new MarunthagamException(org.springframework.http.HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require("inventory.stock.view");
        assertThatThrownBy(() -> TenantContext.callAs(tenant, UUID.randomUUID(), () -> service.pickBatches(null, null, false, 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_PERMISSION_DENIED"));
    }
}
