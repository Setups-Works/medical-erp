package com.setupsworks.marunthagam.modules.sales.service;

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
import java.time.Instant;
import java.time.LocalDate;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.StockIssues;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceStore.Filter;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceStore.Row;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceStore.Summary;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceService.Filters;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

/** The list's rules with the store faked: permission first, validation, filter, summary, paging, money text. */
class SalesInvoiceServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final SalesInvoiceStore store = mock(SalesInvoiceStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final SalesInvoiceService service = new SalesInvoiceService(store, permissions, new SalesProperties(366, 5),
            mock(PartyDiscounts.class), mock(StockIssues.class), mock(FinancialYearLookup.class),
            mock(NumberSeriesFacade.class), mock(SettingsFacade.class), mock(com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.class), mock(AuditRecorder.class), Clock.systemUTC(),
            mock(org.springframework.context.ApplicationEventPublisher.class),
            mock(com.setupsworks.marunthagam.modules.party.api.CreditGate.class),
            mock(com.setupsworks.marunthagam.modules.party.api.CustomerDues.class),
            mock(com.setupsworks.marunthagam.modules.sales.api.TenderAccounts.class),
            mock(com.setupsworks.marunthagam.modules.party.api.CustomerLookup.class), mock(DistributorRateService.class),
            mock(com.setupsworks.marunthagam.modules.sales.api.PrescriptionCheck.class), mock(SellerTaxes.class),
            mock(TradeInvoiceFacts.class), mock(com.setupsworks.marunthagam.modules.sales.repository.TradeInvoiceStore.class),
            mock(com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock.class));

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static Filters only(String q, String status) {
        return new Filters(q, status, null, null, null, null, null);
    }

    private static void assertCode(Supplier<?> call, String code, int httpStatus) {
        assertThatThrownBy(call::get).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(httpStatus);
        });
    }

    private void emptyStore() {
        when(store.summary(eq(tenant), any())).thenReturn(new Summary(0, BigDecimal.ZERO, 0));
    }

    @Test
    void needsThePermissionAndTouchesNothingWithout() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(SalesInvoiceService.VIEW);
        assertCode(() -> asUser(() -> service.list(only(null, null), 0, 25)), "COMMON_PERMISSION_DENIED", 403);
        verifyNoInteractions(store);
    }

    @Test
    void badSearchStatusAndRangeAreRefusedBeforeTheStore() {
        assertCode(() -> asUser(() -> service.list(only(" a ", null), 0, 25)), "SALES_SEARCH_TOO_SHORT", 400);
        assertCode(() -> asUser(() -> service.list(only(null, "DRAFT"), 0, 25)), "SALES_STATUS_INVALID", 400);
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, null, null, d, d.minusDays(1)), 0, 25)),
                "SALES_DATE_RANGE_INVALID", 400);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, null, null, d, d.plusDays(366)), 0, 25)),
                "SALES_DATE_RANGE_INVALID", 400);
        verify(store, never()).summary(any(), any());
    }

    @Test
    void unknownBranchOrCustomerIsA404() {
        UUID id = UUID.randomUUID();
        when(store.branchExists(tenant, id)).thenReturn(false);
        when(store.customerExists(tenant, id)).thenReturn(false);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, null, id, null, null), 0, 25)),
                "SALES_BRANCH_NOT_FOUND", 404);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, id, null, null, null), 0, 25)),
                "SALES_CUSTOMER_NOT_FOUND", 404);
        verify(store, never()).summary(any(), any());
    }

    @Test
    void blankInputMeansNoFilterAndStatusAllLeavesStatusOpen() {
        emptyStore();
        asUser(() -> service.list(only("   ", "  "), 0, 25));
        asUser(() -> service.list(only("Ravi  Kumar", "cancelled"), 0, 25));
        asUser(() -> service.list(only(null, "all"), 0, 25));
        ArgumentCaptor<Filter> f = ArgumentCaptor.forClass(Filter.class);
        verify(store, org.mockito.Mockito.times(3)).summary(eq(tenant), f.capture());
        assertThat(f.getAllValues().get(0).status()).isNull();
        assertThat(f.getAllValues().get(0).pattern()).isNull();
        assertThat(f.getAllValues().get(1).status()).isEqualTo("CANCELLED");
        assertThat(f.getAllValues().get(1).pattern()).isEqualTo("%ravi kumar%");
        assertThat(f.getAllValues().get(2).status()).isNull();
    }

    @Test
    void searchWildcardsAreEscaped() {
        emptyStore();
        asUser(() -> service.list(only("50%_x", null), 0, 25));
        ArgumentCaptor<Filter> f = ArgumentCaptor.forClass(Filter.class);
        verify(store).summary(eq(tenant), f.capture());
        assertThat(f.getValue().pattern()).isEqualTo("%50\\%\\_x%");
    }

    @Test
    void mapsRowsToMoneyTextWorksOutPagesAndReportsTheSummaryAndUnbuiltActions() {
        Row r = new Row(UUID.randomUUID(), "INV/26-27/000001", LocalDate.of(2026, 12, 1), UUID.randomUUID(), "Main",
                null, null, null, "POSTED", "RETAIL", 3, new BigDecimal("100"), new BigDecimal("5"), new BigDecimal("95"),
                new BigDecimal("4.75"), new BigDecimal("0.25"), new BigDecimal("100"), Instant.parse("2026-12-01T05:00:00Z"));
        when(store.summary(eq(tenant), any())).thenReturn(new Summary(26, new BigDecimal("2500.5"), 2));
        when(store.page(eq(tenant), any(), eq(25), eq(25))).thenReturn(List.of(r));
        var page = asUser(() -> service.list(only(null, null), 1, 25));
        assertThat(page.totalItems()).isEqualTo(26);
        assertThat(page.totalPages()).isEqualTo(2);
        assertThat(page.summary().invoiceCount()).isEqualTo(26);
        assertThat(page.summary().netTotal()).isEqualTo("2500.5000");
        assertThat(page.summary().cancelledCount()).isEqualTo(2);
        var item = page.items().get(0);
        assertThat(item.gross()).isEqualTo("100.0000");
        assertThat(item.discount()).isEqualTo("5.0000");
        assertThat(item.taxable()).isEqualTo("95.0000");
        assertThat(item.tax()).isEqualTo("4.7500");
        assertThat(item.roundOff()).isEqualTo("0.2500");
        assertThat(item.net()).isEqualTo("100.0000");
        assertThat(item.lineCount()).isEqualTo(3);
        assertThat(page.actions()).extracting(a -> a.key().name()).containsExactly("REPRINT", "SHARE", "CANCEL");
        assertThat(page.actions()).allSatisfy(a -> {
            assertThat(a.reason()).isNotBlank();
        });
        assertThat(page.actions().get(0).available()).isTrue();
        assertThat(page.actions().get(1).available()).isFalse();
        assertThat(page.actions().get(2).available()).isFalse();
    }

    @Test
    void aPageBeyondTheEndIsEmptyWithoutAskingForRows() {
        when(store.summary(eq(tenant), any())).thenReturn(new Summary(3, new BigDecimal("30"), 0));
        var page = asUser(() -> service.list(only(null, null), 5, 25));
        assertThat(page.items()).isEmpty();
        assertThat(page.totalPages()).isEqualTo(1);
        verify(store, never()).page(any(), any(), anyInt(), anyInt());
    }

    @Test
    void detailNeedsThePermissionAndTouchesNothingWithout() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(SalesInvoiceService.VIEW);
        assertCode(() -> asUser(() -> service.get(UUID.randomUUID())), "COMMON_PERMISSION_DENIED", 403);
        verifyNoInteractions(store);
    }

    @Test
    void detailOfAnUnknownDraftOrOtherTenantsInvoiceIsA404() {
        UUID id = UUID.randomUUID();
        when(store.find(tenant, id)).thenReturn(java.util.Optional.empty());
        assertCode(() -> asUser(() -> service.get(id)), "SALES_INVOICE_NOT_FOUND", 404);
        verify(store, never()).lines(any(), any());
    }

    @Test
    void detailMapsMoneyTextTaxSumLinesAndTheUnbuiltActions() {
        UUID id = UUID.randomUUID();
        var h = new SalesInvoiceStore.Header(id, "INV/1", LocalDate.of(2026, 12, 1), UUID.randomUUID(), "Main",
                UUID.randomUUID(), "Test Medicals", "CANCELLED", "RETAIL", null, null, null, null,
                new BigDecimal("100"), new BigDecimal("5"), new BigDecimal("95"), new BigDecimal("2.375"),
                new BigDecimal("2.375"), BigDecimal.ZERO, new BigDecimal("1"), new BigDecimal("0.25"),
                new BigDecimal("100"), Instant.parse("2026-12-01T05:00:00Z"), Instant.parse("2026-12-02T05:00:00Z"),
                "Returned", "Asha", 4, "A4", false, false, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, UUID.randomUUID(),
                "Meena Kumar", "TNPC-1001", "33");
        var l = new SalesInvoiceStore.Line(UUID.randomUUID(), null, 1, UUID.randomUUID(), "Tab", null, null,
                new BigDecimal("2"), BigDecimal.ZERO, null, new BigDecimal("50"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("5"), new BigDecimal("95"), BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO,
                new BigDecimal("100"), "3004");
        when(store.find(tenant, id)).thenReturn(java.util.Optional.of(h));
        when(store.lines(tenant, id)).thenReturn(List.of(l));
        var d = asUser(() -> service.get(id));
        assertThat(d.totals().tax()).isEqualTo("5.7500");
        assertThat(d.totals().cess()).isEqualTo("1.0000");
        assertThat(d.totals().net()).isEqualTo("100.0000");
        assertThat(d.customer().partyId()).isNull();
        assertThat(d.lines()).hasSize(1);
        assertThat(d.lines().get(0).qty()).isEqualTo("2.0000");
        assertThat(d.lines().get(0).mrp()).isNull();
        assertThat(d.cancelReason()).isEqualTo("Returned");
        assertThat(d.version()).isEqualTo(4);
        assertThat(d.actions()).extracting(a -> a.key().name())
                .containsExactly("REPRINT", "SHARE_WHATSAPP", "SHARE_SMS", "CANCEL");
        assertThat(d.actions()).allSatisfy(a -> {
            assertThat(a.available()).isFalse();
            assertThat(a.reason()).isNotBlank();
        });
    }
}
