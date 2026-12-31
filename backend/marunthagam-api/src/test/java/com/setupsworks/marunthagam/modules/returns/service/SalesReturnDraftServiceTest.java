package com.setupsworks.marunthagam.modules.returns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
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
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear.YearRef;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade.IssuedNumber;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnPlace;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnableLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules.RestockState;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;
import com.setupsworks.marunthagam.modules.returns.domain.SoldLine;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnCancelRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnLineResponse;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldBillRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldLineRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The draft rules with the repositories faked: every refusal, pro-rating and idempotency. */
class SalesReturnDraftServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final UUID invoiceId = UUID.randomUUID();
    private final UUID lineId = UUID.randomUUID();
    private final UUID otherLineId = UUID.randomUUID();

    private final SalesReturnRepository returns = mock(SalesReturnRepository.class);
    private final SalesReturnLineRepository returnLines = mock(SalesReturnLineRepository.class);
    private final SoldBillRepository bills = mock(SoldBillRepository.class);
    private final SoldLineRepository soldLines = mock(SoldLineRepository.class);
    private final ReturnPlaceRepository places = mock(ReturnPlaceRepository.class);
    private final LookupLists lookups = mock(LookupLists.class);
    private final SalesReturnService reads = mock(SalesReturnService.class);
    private final ReturnBranches branches = mock(ReturnBranches.class);
    private final BranchFiscalYear years = mock(BranchFiscalYear.class);
    private final NumberSeriesFacade numbers = mock(NumberSeriesFacade.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final SalesReturnDraftService service = new SalesReturnDraftService(returns, returnLines, bills,
            soldLines, places, reads, lookups, branches, years, numbers, audit, new SalesReturnProperties(2, 20, Set.of()),
            Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC), org.mockito.Mockito.mock(com.setupsworks.marunthagam.modules.approval.api.ApprovalGate.class));

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static void assertCode(Supplier<?> call, String code, int httpStatus) {
        assertThatThrownBy(call::get).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(httpStatus);
        });
    }

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    private void invoiceWithLines(String qty, String returned) {
        when(branches.usable(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main shop", "MAIN", true)));
        when(lookups.options("sales_return_reason")).thenReturn(List.of(new LookupItem("DAMAGED", "Damaged")));
        SoldBill bill = mock(SoldBill.class);
        when(bill.getId()).thenReturn(invoiceId);
        when(bill.getDocNo()).thenReturn("INV/1");
        when(bill.getPartyName()).thenReturn("Asha");
        when(bill.getBranchId()).thenReturn(branch);
        when(bills.findPosted(eq(tenant), anyCollection(), eq(invoiceId))).thenReturn(Optional.of(bill));
        SoldLine line = mock(SoldLine.class);
        when(line.getId()).thenReturn(lineId);
        when(line.getItemId()).thenReturn(UUID.randomUUID());
        when(line.getItemName()).thenReturn("Amoxicillin");
        when(line.getBatchNo()).thenReturn("AMX-01");
        when(line.getQty()).thenReturn(d(qty));
        when(line.getRate()).thenReturn(d("10.0000"));
        when(line.getGstRate()).thenReturn(d("12.0000"));
        when(line.getTaxable()).thenReturn(d("50.0000"));
        when(line.getCgst()).thenReturn(d("3.0000"));
        when(line.getSgst()).thenReturn(d("3.0000"));
        when(line.getIgst()).thenReturn(d("0.0000"));
        when(line.getLineTotal()).thenReturn(d("56.0000"));
        when(soldLines.returnable(tenant, invoiceId)).thenReturn(List.of(new ReturnableLine(line, d(returned))));
        ReturnPlace place = mock(ReturnPlace.class);
        when(place.getId()).thenReturn(branch);
        when(places.getReferenceById(branch)).thenReturn(place);
        when(years.on(branch, LocalDate.of(2026, 12, 8))).thenReturn(Optional.of(new YearRef(UUID.randomUUID(),
                LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31))));
        when(numbers.next(eq(branch), eq("SR"), any(), eq(null))).thenReturn(new IssuedNumber(UUID.randomUUID(),
                "SR/26-27/00001", 1));
    }

    private SalesReturnCreateRequest cmd(SalesReturnLineRequest... lines) {
        return new SalesReturnCreateRequest(invoiceId, "DAMAGED", null, List.of(lines));
    }

    @Test
    void proRatesTheSoldLineAndSumsTheTotalsHalfUp() {
        invoiceWithLines("3", "0");
        when(reads.detail(any())).thenReturn(new SalesReturnDetailResponse(UUID.randomUUID(), "SR/1",
                LocalDate.of(2026, 12, 8), branch, "Main", UUID.randomUUID(), null, "Asha", null, "DAMAGED",
                "Damaged", null, "DRAFT", "0", "0", "0", "0", "0", "0", "0", null, null, null, Instant.now(), 0,
                List.of(), null, false));
        asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", "saleable")), null));
        ArgumentCaptor<SalesReturn> header = ArgumentCaptor.forClass(SalesReturn.class);
        ArgumentCaptor<SalesReturnLine> line = ArgumentCaptor.forClass(SalesReturnLine.class);
        verify(bills).lock(tenant, invoiceId);
        verify(returns).save(header.capture());
        verify(returnLines).save(line.capture());
        SalesReturnLine l = line.getValue();
        assertThat(l.getTaxable()).isEqualTo(d("16.6667"));                 // the line's 50 x 1 / 3
        assertThat(l.getCgst()).isEqualTo(d("1.0000"));                    // 3.0000 x 1 / 3
        assertThat(l.getLineTotal()).isEqualTo(d("18.6667"));              // 56 / 3 = 18.66667 half up
        assertThat(l.getRestockState()).isEqualTo(RestockState.SALEABLE);
        assertThat(l.getLineNo()).isEqualTo(1);
        SalesReturn saved = header.getValue();
        assertThat(saved.getReturnNo()).isEqualTo("SR/26-27/00001");
        assertThat(saved.getReturnDate()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(saved.getPlace().getId()).isEqualTo(branch);
        assertThat(saved.getCustomerName()).isEqualTo("Asha");
        assertThat(saved.isNoBill()).isFalse();
        assertThat(saved.getTotals().getGrand()).isEqualTo(d("18.6667"));
        assertThat(saved.getTotals().getTaxable()).isEqualTo(d("16.6667"));
    }

    @Test
    void refusesMoreThanIsStillReturnable() {
        invoiceWithLines("5", "3");
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "2.0001", null)), null)),
                "RETURNS_QTY_EXCEEDS_SOLD", 422);
        verify(returns, never()).save(any());
        verify(numbers, never()).next(any(), any(), any(), any());
    }

    @Test
    void refusesBadRequestsBeforeTouchingTheInvoice() {
        invoiceWithLines("5", "0");
        assertCode(() -> asUser(() -> service.create(new SalesReturnCreateRequest(null, "DAMAGED", null,
                List.of(new SalesReturnLineRequest(lineId, "1", null))), null)), "RETURNS_SALES_INVOICE_REQUIRED", 400);
        assertCode(() -> asUser(() -> service.create(new SalesReturnCreateRequest(invoiceId, "NOPE", null,
                List.of(new SalesReturnLineRequest(lineId, "1", null))), null)), "RETURNS_SALES_REASON_INVALID", 400);
        assertCode(() -> asUser(() -> service.create(cmd(), null)), "RETURNS_SALES_LINES_REQUIRED", 400);
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", null),
                new SalesReturnLineRequest(otherLineId, "1", null), new SalesReturnLineRequest(UUID.randomUUID(), "1", null)), null)),
                "RETURNS_SALES_TOO_MANY_LINES", 400);
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(null, "1", null)), null)),
                "RETURNS_SALES_LINE_REQUIRED", 400);
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", null),
                new SalesReturnLineRequest(lineId, "1", null)), null)), "RETURNS_SALES_DUPLICATE_LINE", 422);
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "0", null)), null)),
                "RETURNS_SALES_QTY_INVALID", 400);
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", "MAYBE")), null)),
                "RETURNS_SALES_RESTOCK_STATE_INVALID", 400);
        assertCode(() -> asUser(() -> service.create(new SalesReturnCreateRequest(invoiceId, "DAMAGED", "x".repeat(501),
                List.of(new SalesReturnLineRequest(lineId, "1", null))), null)), "RETURNS_SALES_NOTES_INVALID", 400);
        verify(returns, never()).save(any());
    }

    @Test
    void anInvoiceOfNoUsableBranchIsNotFoundAndALineOfAnotherInvoiceToo() {
        invoiceWithLines("5", "0");
        when(bills.findPosted(eq(tenant), anyCollection(), eq(invoiceId))).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", null)), null)),
                "RETURNS_SALES_INVOICE_NOT_FOUND", 404);
        invoiceWithLines("5", "0");
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(otherLineId, "1", null)), null)),
                "RETURNS_SALES_LINE_NOT_ON_INVOICE", 404);
        when(branches.usable(tenant)).thenReturn(List.of());
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", null)), null)),
                "RETURNS_SALES_INVOICE_NOT_FOUND", 404);
    }

    @Test
    void noFinancialYearForTodayIsRefused() {
        invoiceWithLines("5", "0");
        when(years.on(branch, LocalDate.of(2026, 12, 8))).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", null)), null)),
                "RETURNS_SALES_NO_FINANCIAL_YEAR", 422);
        verify(numbers, never()).next(any(), any(), any(), any());
    }

    @Test
    void theSameKeyForADifferentInvoiceIsAMismatchAndTheSameOneReplays() {
        UUID key = UUID.randomUUID();
        UUID earlier = UUID.randomUUID();
        SalesReturn first = mock(SalesReturn.class);
        when(returns.findByTenantIdAndIdempotencyKey(tenant, key)).thenReturn(Optional.of(first));
        var detail = new SalesReturnDetailResponse(earlier, "SR/1", LocalDate.of(2026, 12, 8), branch, "Main",
                UUID.randomUUID(), null, "Asha", new SalesReturnInvoiceResponse(invoiceId, "INV/1",
                        LocalDate.of(2026, 12, 1)), "DAMAGED", "Damaged", null, "DRAFT", "0", "0", "0", "0", "0", "0",
                "0", null, null, null, Instant.now(), 0, List.of(new SalesReturnLineResponse(1, lineId,
                        UUID.randomUUID(), "Amoxicillin", null, null, "1", "1", "12", "1", "0", "0", "0", "1",
                        "PENDING", null)), null, false);
        when(reads.detail(first)).thenReturn(detail);
        var replay = asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", null)), key));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.salesReturn().id()).isEqualTo(earlier);
        assertCode(() -> asUser(() -> service.create(new SalesReturnCreateRequest(UUID.randomUUID(), "DAMAGED", null,
                List.of(new SalesReturnLineRequest(lineId, "1", null))), key)), "COMMON_IDEMPOTENCY_MISMATCH", 422);
        assertCode(() -> asUser(() -> service.create(cmd(new SalesReturnLineRequest(lineId, "1", null),
                new SalesReturnLineRequest(otherLineId, "1", null)), key)), "COMMON_IDEMPOTENCY_MISMATCH", 422);
        verify(returns, never()).save(any());
    }

    @Test
    void onlyADraftCanBeCancelledAndTheVersionMustMatch() {
        UUID id = UUID.randomUUID();
        SalesReturn posted = mock(SalesReturn.class);
        when(posted.getStatus()).thenReturn(SalesReturnStatus.POSTED);
        when(posted.getVersion()).thenReturn(3L);
        when(returns.findForUpdate(tenant, id)).thenReturn(Optional.of(posted));
        assertCode(() -> asUser(() -> service.cancel(id, new SalesReturnCancelRequest("Entered twice"), 9)), "COMMON_VERSION_CONFLICT", 409);
        assertCode(() -> asUser(() -> service.cancel(id, new SalesReturnCancelRequest("Entered twice"), 3)),
                "RETURNS_SALES_NOT_CANCELLABLE", 409);
        when(returns.findForUpdate(tenant, id)).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.cancel(id, new SalesReturnCancelRequest("x"), 3)), "RETURNS_SALES_RETURN_NOT_FOUND", 404);
        verify(posted, never()).cancel(any(), any(), any());
    }
}
