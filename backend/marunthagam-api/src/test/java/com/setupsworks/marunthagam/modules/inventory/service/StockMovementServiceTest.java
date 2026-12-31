package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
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
import com.setupsworks.marunthagam.modules.inventory.domain.MovementDirection;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementType;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementStore;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementStore.Filter;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementStore.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementStore.Summary;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore.ItemHeader;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Movement history service without a database: permission, period, type, search, ids, mapping, paging. */
class StockMovementServiceTest {

    // 2026-12-04 23:00 UTC is already 2026-12-05 in India: "today" is the pharmacy's day.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T23:00:00Z"), ZoneOffset.UTC);

    private final MovementStore store = mock(MovementStore.class);
    private final StockStore stock = mock(StockStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final StockMovementService service = new StockMovementService(store, stock,
            new InventoryLimitsProperties(List.of(30), 100, 366, 30), permissions, CLOCK);
    private final UUID tenant = UUID.randomUUID();

    private StockMovementService.MovementPage call(LocalDate from, LocalDate to, String type,
            MovementDirection direction, UUID item, String q, UUID branch, int page, int size) {
        return TenantContext.callAs(tenant, UUID.randomUUID(),
                () -> service.list(from, to, type, direction, item, q, branch, page, size));
    }

    private void expect(String code, int status, Runnable r) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(status);
        });
    }

    @Test
    void defaultsToTheLastThirtyIndiaDaysAndMapsRowsAndSummary() {
        UUID id = UUID.randomUUID();
        when(store.summary(any())).thenReturn(new Summary(new BigDecimal("10"), new BigDecimal("3.5"), 2));
        when(store.page(any(), anyInt(), anyInt())).thenReturn(List.of(new Row(id,
                Instant.parse("2026-12-01T05:00:00Z"), "ADJUSTMENT", new BigDecimal("-3.5"), UUID.randomUUID(), "B1",
                UUID.randomUUID(), "AMX", "Amoxicillin", UUID.randomUUID(), "Main shop", "STOCK_ADJUSTMENT",
                UUID.randomUUID(), "ADJ/26-27/000001")));

        var page = call(null, null, null, null, null, null, null, 0, 25);

        verify(permissions).require("inventory.stock.view");
        assertThat(page.to()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(page.from()).isEqualTo(LocalDate.of(2026, 11, 6));
        assertThat(page.types()).containsExactlyElementsOf(MovementType.names());
        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).qtyChange()).isEqualTo("-3.5000");
        assertThat(page.items().get(0).sourceNo()).isEqualTo("ADJ/26-27/000001");
        assertThat(page.summary().inQty()).isEqualTo("10.0000");
        assertThat(page.summary().outQty()).isEqualTo("3.5000");
        assertThat(page.summary().netQty()).isEqualTo("6.5000");
        assertThat(page.summary().movementCount()).isEqualTo(2);
        assertThat(page.totalItems()).isEqualTo(2);
        ArgumentCaptor<Filter> f = forClass(Filter.class);
        verify(store).summary(f.capture());
        assertThat(f.getValue().direction()).isEqualTo(MovementDirection.ALL);
        // 2026-11-06 00:00 IST .. 2026-12-06 00:00 IST (exclusive)
        assertThat(f.getValue().start()).isEqualTo(Instant.parse("2026-11-05T18:30:00Z"));
        assertThat(f.getValue().endExclusive()).isEqualTo(Instant.parse("2026-12-05T18:30:00Z"));
    }

    @Test
    void anInvertedOrTooLongPeriodIsRefusedBeforeAnyQuery() {
        expect("INVENTORY_DATE_RANGE_INVALID", 400, () -> call(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 4),
                null, null, null, null, null, 0, 25));
        expect("INVENTORY_DATE_RANGE_INVALID", 400, () -> call(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 4),
                null, null, null, null, null, 0, 25));
        LocalDate to = LocalDate.of(2026, 12, 4);
        when(store.summary(any())).thenReturn(new Summary(BigDecimal.ZERO, BigDecimal.ZERO, 0));
        call(to.minusDays(365), to, null, null, null, null, null, 0, 25); // exactly 366 days is fine
        expect("INVENTORY_DATE_RANGE_INVALID", 400, () -> call(to.minusDays(366), to, null, null, null, null, null, 0, 25));
    }

    @Test
    void anUnknownTypeIsRefusedAndAKnownOneIsPassedOn() {
        expect("INVENTORY_MOVEMENT_TYPE_INVALID", 400, () -> call(null, null, "sale", null, null, null, null, 0, 25));
        expect("INVENTORY_MOVEMENT_TYPE_INVALID", 400, () -> call(null, null, "BOGUS", null, null, null, null, 0, 25));
        when(store.summary(any())).thenReturn(new Summary(BigDecimal.ZERO, BigDecimal.ZERO, 0));
        call(null, null, " SALE ", MovementDirection.OUT, null, null, null, 0, 25);
        ArgumentCaptor<Filter> f = forClass(Filter.class);
        verify(store).summary(f.capture());
        assertThat(f.getValue().type()).isEqualTo("SALE");
        assertThat(f.getValue().direction()).isEqualTo(MovementDirection.OUT);
    }

    @Test
    void shortSearchForeignItemAndForeignBranchAreRefused() {
        expect("INVENTORY_SEARCH_TOO_SHORT", 400, () -> call(null, null, null, null, null, "x", null, 0, 25));
        UUID item = UUID.randomUUID();
        when(stock.item(tenant, item)).thenReturn(Optional.empty());
        expect("INVENTORY_ITEM_NOT_FOUND", 404, () -> call(null, null, null, null, item, null, null, 0, 25));
        UUID branch = UUID.randomUUID();
        when(stock.branchExists(tenant, branch)).thenReturn(false);
        expect("INVENTORY_BRANCH_NOT_FOUND", 404, () -> call(null, null, null, null, null, null, branch, 0, 25));
        verify(store, never()).summary(any());
    }

    @Test
    void aKnownItemPassesAndABlankSearchMeansNoSearch() {
        UUID item = UUID.randomUUID();
        when(stock.item(tenant, item)).thenReturn(Optional.of(new ItemHeader(item, "AMX", "Amoxicillin")));
        when(store.summary(any())).thenReturn(new Summary(BigDecimal.ZERO, BigDecimal.ZERO, 0));
        call(null, null, "", null, item, "   ", null, 0, 25);
        ArgumentCaptor<Filter> f = forClass(Filter.class);
        verify(store).summary(f.capture());
        assertThat(f.getValue().itemId()).isEqualTo(item);
        assertThat(f.getValue().search()).isNull();
        assertThat(f.getValue().type()).isNull();
    }

    @Test
    void aPageBeyondTheRowsIsEmptyWithoutAQuery() {
        when(store.summary(any())).thenReturn(new Summary(BigDecimal.TEN, BigDecimal.ONE, 30));
        var page = call(null, null, null, null, null, null, null, 7, 25);
        assertThat(page.items()).isEmpty();
        assertThat(page.totalPages()).isEqualTo(2);
        verify(store, never()).page(any(), anyInt(), anyInt());
    }
}
