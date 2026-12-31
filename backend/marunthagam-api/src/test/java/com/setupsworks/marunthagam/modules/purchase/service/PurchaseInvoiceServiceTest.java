package com.setupsworks.marunthagam.modules.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceStore.Filter;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceStore.Row;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInvoiceService.Filters;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

/** The list's rules with the store faked: permission first, search / status / date checks, filter, paging, text. */
class PurchaseInvoiceServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final PurchaseInvoiceStore store = mock(PurchaseInvoiceStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final PurchaseInvoiceService service = new PurchaseInvoiceService(store, permissions);

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static Filters only(String status, String q) {
        return new Filters(status, null, null, q, null, null);
    }

    private static void assertCode(Supplier<?> call, String code, int httpStatus) {
        assertThatThrownBy(call::get).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(httpStatus);
        });
    }

    @Test
    void needsThePermissionAndTouchesNothingWithout() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(PurchaseInvoiceService.VIEW);
        assertCode(() -> asUser(() -> service.list(only(null, null), 0, 25)), "COMMON_PERMISSION_DENIED", 403);
        verifyNoInteractions(store);
    }

    @Test
    void shortSearchBadStatusAndBackwardsRangeAreRefusedBeforeTheStore() {
        assertCode(() -> asUser(() -> service.list(only(null, " a "), 0, 25)), "PURCHASE_SEARCH_TOO_SHORT", 400);
        assertCode(() -> asUser(() -> service.list(only("CANCELLED", null), 0, 25)), "PURCHASE_INVOICE_STATUS_INVALID",
                400);
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, null, d, d.minusDays(1)), 0, 25)),
                "PURCHASE_INVOICE_DATE_RANGE_INVALID", 400);
        verify(store, never()).count(any(), any());
    }

    @Test
    void blankSearchAndStatusMeanNoFilterAndStatusIsUpperCased() {
        when(store.count(eq(tenant), any())).thenReturn(0L);
        asUser(() -> service.list(only("  ", "   "), 0, 25));
        asUser(() -> service.list(only("reversed", "Alpha  Pharma"), 0, 25));
        ArgumentCaptor<Filter> f = ArgumentCaptor.forClass(Filter.class);
        verify(store, org.mockito.Mockito.times(2)).count(eq(tenant), f.capture());
        assertThat(f.getAllValues().get(0).status()).isNull();
        assertThat(f.getAllValues().get(0).pattern()).isNull();
        assertThat(f.getAllValues().get(1).status()).isEqualTo("REVERSED");
        // Inner spaces collapse; the pattern is lower-case "contains".
        assertThat(f.getAllValues().get(1).pattern()).isEqualTo("%alpha pharma%");
    }

    @Test
    void searchWildcardsAreEscaped() {
        when(store.count(eq(tenant), any())).thenReturn(0L);
        asUser(() -> service.list(only(null, "50%_x"), 0, 25));
        ArgumentCaptor<Filter> f = ArgumentCaptor.forClass(Filter.class);
        verify(store).count(eq(tenant), f.capture());
        assertThat(f.getValue().pattern()).isEqualTo("%50\\%\\_x%");
    }

    @Test
    void mapsRowsToMoneyTextAtFourDecimalsAndWorksOutPages() {
        Row r = new Row(UUID.randomUUID(), UUID.randomUUID(), "Main", "PI/26-27/00001", LocalDate.of(2026, 12, 1),
                UUID.randomUUID(), "Alpha", "S-1", LocalDate.of(2026, 11, 30), "DRAFT", new BigDecimal("100"),
                new BigDecimal("5.5"), new BigDecimal("0"), new BigDecimal("105.50"), 2);
        when(store.count(eq(tenant), any())).thenReturn(26L);
        when(store.page(eq(tenant), any(), eq(25), eq(25))).thenReturn(List.of(r));
        var page = asUser(() -> service.list(only(null, null), 1, 25));
        assertThat(page.totalItems()).isEqualTo(26);
        assertThat(page.totalPages()).isEqualTo(2);
        assertThat(page.page()).isEqualTo(1);
        var item = page.items().get(0);
        assertThat(item.taxableTotal()).isEqualTo("100.0000");
        assertThat(item.taxTotal()).isEqualTo("5.5000");
        assertThat(item.discountTotal()).isEqualTo("0.0000");
        assertThat(item.grandTotal()).isEqualTo("105.5000");
        assertThat(item.version()).isEqualTo(2);
    }

    @Test
    void aPageBeyondTheEndIsEmptyWithoutAskingForRows() {
        when(store.count(eq(tenant), any())).thenReturn(3L);
        var page = asUser(() -> service.list(only(null, null), 5, 25));
        assertThat(page.items()).isEmpty();
        assertThat(page.totalPages()).isEqualTo(1);
        verify(store, never()).page(any(), any(), anyInt(), anyInt());
    }
}
