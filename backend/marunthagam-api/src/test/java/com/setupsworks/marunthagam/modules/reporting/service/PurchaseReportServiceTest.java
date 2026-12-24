package com.setupsworks.marunthagam.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.RegisterFilter;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.Totals;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** Input rules and money formatting of the purchase report, with the history facade mocked. */
class PurchaseReportServiceTest {

    private final PurchaseHistory history = Mockito.mock(PurchaseHistory.class);
    private final PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
    private final PurchaseReportService service = new PurchaseReportService(history, permissions);
    private final UUID tenant = UUID.randomUUID();

    private <T> T asTenant(java.util.function.Supplier<T> call) {
        return TenantContext.callAs(tenant, UUID.randomUUID(), call::get);
    }

    @Test
    void checksPermissionAndFormatsMoneyToFourDecimals() {
        Mockito.when(history.registerTotals(Mockito.eq(tenant), Mockito.any())).thenReturn(new Totals(2,
                new BigDecimal("3000"), new BigDecimal("150.5"), BigDecimal.ZERO, new BigDecimal("3150.50")));
        Mockito.when(history.registerCount(Mockito.eq(tenant), Mockito.any())).thenReturn(0L);

        var page = asTenant(() -> service.invoices(null, null, null, null, null, null, 0, 25));

        Mockito.verify(permissions).require("reporting.purchase.view");
        assertThat(page.totals().taxable()).isEqualTo("3000.0000");
        assertThat(page.totals().tax()).isEqualTo("150.5000");
        assertThat(page.totals().discount()).isEqualTo("0.0000");
        assertThat(page.items()).isEmpty();
        assertThat(page.totalPages()).isZero();
        Mockito.verify(history, Mockito.never()).register(Mockito.any(), Mockito.any(), Mockito.anyInt(),
                Mockito.anyInt());
    }

    @Test
    void normalisesStatusAndSearchBeforeAskingTheFacade() {
        Mockito.when(history.registerTotals(Mockito.any(), Mockito.any())).thenReturn(
                new Totals(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
        asTenant(() -> service.invoices(null, null, null, null, " reversed ", "  pi   42 ", 0, 25));

        ArgumentCaptor<RegisterFilter> f = ArgumentCaptor.forClass(RegisterFilter.class);
        Mockito.verify(history).registerCount(Mockito.eq(tenant), f.capture());
        assertThat(f.getValue().status()).isEqualTo("REVERSED");
        assertThat(f.getValue().q()).isEqualTo("pi 42");
    }

    @Test
    void rejectsBadInputWithTheDocumentedCodes() {
        assertThat(code(() -> service.invoices(null, null, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 5, 1), null,
                null, 0, 25))).isEqualTo("REPORTING_RANGE_INVALID");
        assertThat(code(() -> service.invoices(null, null, null, null, "DRAFT", null, 0, 25)))
                .isEqualTo("REPORTING_STATUS_INVALID");
        assertThat(code(() -> service.invoices(null, null, null, null, null, " p ", 0, 25)))
                .isEqualTo("REPORTING_SEARCH_TOO_SHORT");
        assertThat(code(() -> service.items(null, null, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 5, 1), 0, 25)))
                .isEqualTo("REPORTING_RANGE_INVALID");
    }

    @Test
    void itemWiseIsEmptyPastTheEndWithoutQueryingRows() {
        Mockito.when(history.itemTotalsCount(Mockito.eq(tenant), Mockito.any())).thenReturn(3L);
        var page = asTenant(() -> service.items(null, null, null, null, 5, 25));
        assertThat(page.items()).isEqualTo(List.of());
        assertThat(page.totalItems()).isEqualTo(3);
        assertThat(page.totalPages()).isEqualTo(1);
    }

    @Test
    void supplierWiseIsEmptyPastTheEndAndRejectsABadRange() {
        Mockito.when(history.supplierTotalsCount(Mockito.eq(tenant), Mockito.any())).thenReturn(3L);
        var page = asTenant(() -> service.suppliers(null, null, null, 5, 25));
        assertThat(page.items()).isEqualTo(List.of());
        assertThat(page.totalItems()).isEqualTo(3);
        assertThat(code(() -> service.suppliers(null, java.time.LocalDate.parse("2026-06-01"),
                java.time.LocalDate.parse("2026-05-01"), 0, 25))).isEqualTo("REPORTING_RANGE_INVALID");
    }

    private String code(Runnable call) {
        Throwable t = org.assertj.core.api.Assertions.catchThrowable(() -> asTenant(() -> {
            call.run();
            return null;
        }));
        assertThatThrownBy(() -> {
            throw t;
        }).isInstanceOf(MarunthagamException.class);
        return ((MarunthagamException) t).code();
    }
}
