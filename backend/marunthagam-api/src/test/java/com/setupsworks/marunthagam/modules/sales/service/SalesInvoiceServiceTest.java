package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.StockIssues;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesLine;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceFilter;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesInvoiceMapper;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository.InvoiceRow;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository.ListTotals;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReferenceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleBranchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalePharmacistRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.OngoingStubbing;
import org.springframework.http.HttpStatus;

/** The list's rules with the repositories faked: permission first, validation, filter, summary, paging, money text. */
class SalesInvoiceServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final SalesInvoiceRepository invoices = mock(SalesInvoiceRepository.class);
    private final InvoiceReadRepository reads = mock(InvoiceReadRepository.class);
    private final InvoiceReferenceRepository references = mock(InvoiceReferenceRepository.class);
    private final SaleBranchRepository branches = mock(SaleBranchRepository.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final SalesInvoiceService service = new SalesInvoiceService(invoices, reads, references, branches,
            mock(SalePharmacistRepository.class), Mappers.getMapper(SalesInvoiceMapper.class), permissions, new SalesProperties(366, 5),
            mock(StockIssues.class), mock(FinancialYearLookup.class),
            mock(NumberSeriesFacade.class), mock(SettingsFacade.class), mock(com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.class), mock(AuditRecorder.class), Clock.systemUTC(),
            mock(org.springframework.context.ApplicationEventPublisher.class),
            mock(com.setupsworks.marunthagam.modules.party.api.CreditGate.class),
            mock(com.setupsworks.marunthagam.modules.party.api.CustomerDues.class),
            mock(com.setupsworks.marunthagam.modules.sales.api.TenderAccounts.class),
            mock(com.setupsworks.marunthagam.modules.party.api.CustomerLookup.class), mock(DistributorRateService.class),
            mock(com.setupsworks.marunthagam.modules.sales.api.PrescriptionCheck.class), mock(SellerTaxes.class),
            mock(TradeInvoiceFacts.class),
            mock(com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock.class),
            mock(DispatchDetails.class), mock(com.setupsworks.marunthagam.modules.sales.repository.InvoiceDispatchRepository.class));

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static SalesInvoiceFilter only(String q, String status) {
        return new SalesInvoiceFilter(q, status, null, null, null, null, null, false);
    }

    private static void assertCode(Supplier<?> call, String code, int httpStatus) {
        assertThatThrownBy(call::get).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(httpStatus);
        });
    }

    private OngoingStubbing<ListTotals> whenSummed() {
        return when(reads.sum(eq(tenant), any(), any(), anyBoolean(), any(), anyBoolean(), any(), any(), any(), any(), anyBoolean()));
    }

    private static ListTotals totals(long count, String net, long cancelled) {
        return new ListTotals() {
            @Override
            public long getInvoiceCount() {
                return count;
            }

            @Override
            public BigDecimal getNetTotal() {
                return new BigDecimal(net);
            }

            @Override
            public long getCancelledCount() {
                return cancelled;
            }
        };
    }

    private void noInvoices() {
        whenSummed().thenReturn(totals(0, "0", 0));
    }

    @Test
    void badSearchStatusAndRangeAreRefusedBeforeTheDatabase() {
        assertCode(() -> asUser(() -> service.list(only(" a ", null), 0, 25)), "SALES_SEARCH_TOO_SHORT", 400);
        assertCode(() -> asUser(() -> service.list(only(null, "SHIPPED"), 0, 25)), "SALES_STATUS_INVALID", 400);
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertCode(() -> asUser(() -> service.list(new SalesInvoiceFilter(null, null, null, null, null, d, d.minusDays(1), false), 0, 25)),
                "SALES_DATE_RANGE_INVALID", 400);
        assertCode(() -> asUser(() -> service.list(new SalesInvoiceFilter(null, null, null, null, null, d, d.plusDays(366), false), 0, 25)),
                "SALES_DATE_RANGE_INVALID", 400);
        verifyNoInteractions(reads);
    }

    @Test
    void unknownBranchOrCustomerIsA404() {
        UUID id = UUID.randomUUID();
        when(branches.findByTenantIdAndId(tenant, id)).thenReturn(Optional.empty());
        when(references.existsCustomer(tenant, id)).thenReturn(false);
        assertCode(() -> asUser(() -> service.list(new SalesInvoiceFilter(null, null, null, null, id, null, null, false), 0, 25)),
                "SALES_BRANCH_NOT_FOUND", 404);
        assertCode(() -> asUser(() -> service.list(new SalesInvoiceFilter(null, null, null, id, null, null, null, false), 0, 25)),
                "SALES_CUSTOMER_NOT_FOUND", 404);
        verifyNoInteractions(reads);
    }

    @Test
    void blankInputMeansNoFilterAndStatusAllLeavesStatusOpen() {
        noInvoices();
        asUser(() -> service.list(only("   ", "  "), 0, 25));
        asUser(() -> service.list(only("Ravi  Kumar", "cancelled"), 0, 25));
        asUser(() -> service.list(only(null, "all"), 0, 25));

        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> pattern = ArgumentCaptor.forClass(String.class);
        verify(reads, times(3)).sum(eq(tenant), status.capture(), eq(""), eq(true), any(), eq(true), any(), pattern.capture(), any(), any(), anyBoolean());
        assertThat(status.getAllValues()).containsExactly("", "CANCELLED", "");
        assertThat(pattern.getAllValues()).containsExactly("%", "%ravi kumar%", "%");
    }

    @Test
    void searchWildcardsAreEscaped() {
        noInvoices();
        asUser(() -> service.list(only("50%_x", null), 0, 25));

        verify(reads).sum(eq(tenant), any(), any(), anyBoolean(), any(), anyBoolean(), any(), eq("%50!%!_x%"), any(), any(), anyBoolean());
    }

    @Test
    void mapsRowsToMoneyTextWorksOutPagesAndReportsTheSummaryAndUnbuiltActions() {
        InvoiceRow r = mock(InvoiceRow.class);
        when(r.getDocNo()).thenReturn("INV/26-27/000001");
        when(r.getStatus()).thenReturn("POSTED");
        when(r.getSaleType()).thenReturn("RETAIL");
        when(r.getLineCount()).thenReturn(3L);
        when(r.getGross()).thenReturn(new BigDecimal("100"));
        when(r.getDiscount()).thenReturn(new BigDecimal("5"));
        when(r.getTaxable()).thenReturn(new BigDecimal("95"));
        when(r.getTax()).thenReturn(new BigDecimal("4.75"));
        when(r.getRoundOff()).thenReturn(new BigDecimal("0.25"));
        when(r.getNet()).thenReturn(new BigDecimal("100"));
        whenSummed().thenReturn(totals(26, "2500.5", 2));
        when(reads.findPage(any(), any(), any(), anyBoolean(), any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), eq(25L), eq(25))).thenReturn(List.of(r));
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
        whenSummed().thenReturn(totals(3, "30", 0));
        var page = asUser(() -> service.list(only(null, null), 5, 25));
        assertThat(page.items()).isEmpty();
        assertThat(page.totalPages()).isEqualTo(1);
        verify(reads, never()).findPage(any(), any(), any(), anyBoolean(), any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), anyLong(), anyInt());
    }

    @Test
    void detailNeedsThePermissionAndTouchesNothingWithout() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(SalesInvoiceService.VIEW);
        assertCode(() -> asUser(() -> service.get(UUID.randomUUID())), "COMMON_PERMISSION_DENIED", 403);
        verifyNoInteractions(invoices, reads);
    }

    @Test
    void detailOfAnUnknownDraftOrOtherTenantsInvoiceIsA404() {
        UUID id = UUID.randomUUID();
        when(invoices.findByTenantIdAndIdAndStatusNot(tenant, id, SalesInvoiceStatus.DRAFT)).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.get(id)), "SALES_INVOICE_NOT_FOUND", 404);
        verifyNoInteractions(reads);
    }

    @Test
    void detailMapsMoneyTextTaxSumLinesAndTheUnbuiltActions() {
        UUID id = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-01T05:00:00Z");
        BigDecimal zero = BigDecimal.ZERO;
        SalesInvoice bill = spy(SalesInvoice.counterBill(id, tenant, new SalesInvoice.Place(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "INV/1", LocalDate.of(2026, 12, 1)),
                new SalesInvoice.Buyer(null, null, null, "33", null), new SalesInvoice.Prescribed(null, null, null),
                new SalesInvoice.Totals(new BigDecimal("100"), new BigDecimal("5"), zero, zero, zero, new BigDecimal("95"), new BigDecimal("2.375"), new BigDecimal("2.375"), zero,
                        BigDecimal.ONE, new BigDecimal("0.25"), new BigDecimal("100"), zero, zero),
                null, new SalesInvoice.Tax(false, false), new SalesInvoice.Dispenser(UUID.randomUUID(), "Meena Kumar", "TNPC-1001", "33"), null, user, now));
        bill.addLine(UUID.randomUUID(), new SalesLine.Goods(UUID.randomUUID(), "Tab", null, null, null, null, "3004", null, null, null),
                new SalesLine.Quantity(new BigDecimal("2"), null), new SalesLine.Amounts(new BigDecimal("50"), zero, zero, zero, zero, new BigDecimal("5"), zero,
                        new BigDecimal("95"), BigDecimal.ONE, BigDecimal.ONE, zero, zero, new BigDecimal("100")), null);
        when(bill.getStatus()).thenReturn(SalesInvoiceStatus.CANCELLED);
        when(bill.getCancelReason()).thenReturn("Returned");
        when(bill.getVersion()).thenReturn(4L);
        when(invoices.findByTenantIdAndIdAndStatusNot(tenant, id, SalesInvoiceStatus.DRAFT)).thenReturn(Optional.of(bill));
        InvoiceReadRepository.Names names = mock(InvoiceReadRepository.Names.class);
        when(names.getBranchName()).thenReturn("Main");
        when(reads.findNames(tenant, id)).thenReturn(names);

        var d = asUser(() -> service.get(id));
        assertThat(d.totals().tax()).isEqualTo("5.7500");
        assertThat(d.totals().cess()).isEqualTo("1.0000");
        assertThat(d.totals().net()).isEqualTo("100.0000");
        assertThat(d.customer().partyId()).isNull();
        assertThat(d.branchName()).isEqualTo("Main");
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
