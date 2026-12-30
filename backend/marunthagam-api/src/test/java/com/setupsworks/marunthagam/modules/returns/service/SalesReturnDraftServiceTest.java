package com.setupsworks.marunthagam.modules.returns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.InvoiceLine;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.InvoiceRef;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.Reason;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnWriteStore;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnDraftService.NewLine;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnDraftService.NewReturn;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear.YearRef;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade.IssuedNumber;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The draft rules with the stores faked: permission first, every refusal, pro-rating and idempotency. */
class SalesReturnDraftServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final UUID invoiceId = UUID.randomUUID();
    private final UUID lineId = UUID.randomUUID();
    private final UUID otherLineId = UUID.randomUUID();

    private final SalesReturnWriteStore writes = mock(SalesReturnWriteStore.class);
    private final SalesReturnStore store = mock(SalesReturnStore.class);
    private final SalesReturnService reads = mock(SalesReturnService.class);
    private final ReturnBranches branches = mock(ReturnBranches.class);
    private final BranchFiscalYear years = mock(BranchFiscalYear.class);
    private final NumberSeriesFacade numbers = mock(NumberSeriesFacade.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final SalesReturnDraftService service = new SalesReturnDraftService(writes, store, reads, branches, years,
            numbers, permissions, audit, new SalesReturnProperties(2, 20, Set.of()),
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
        when(store.reasons()).thenReturn(List.of(new Reason("DAMAGED", "Damaged")));
        when(store.invoice(eq(tenant), eq(invoiceId), anyCollection())).thenReturn(Optional.of(new InvoiceRef(
                invoiceId, "INV/1", LocalDate.of(2026, 12, 1), null, "Asha", branch, "Main shop", d("200"))));
        when(store.invoiceLines(tenant, invoiceId)).thenReturn(List.of(new InvoiceLine(lineId, 1, UUID.randomUUID(),
                "Amoxicillin", null, "AMX-01", null, d(qty), d("10.0000"), d("12.0000"), d("50.0000"),
                d("3.0000"), d("3.0000"), d("0.0000"), d("56.0000"), d(returned))));
        when(years.on(branch, LocalDate.of(2026, 12, 8))).thenReturn(Optional.of(new YearRef(UUID.randomUUID(),
                LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31))));
        when(numbers.next(eq(branch), eq("SR"), any(), eq(null))).thenReturn(new IssuedNumber(UUID.randomUUID(),
                "SR/26-27/00001", 1));
        when(writes.insert(any(), any())).thenReturn(UUID.randomUUID());
    }

    private NewReturn cmd(NewLine... lines) {
        return new NewReturn(invoiceId, "DAMAGED", null, List.of(lines));
    }

    @Test
    void permissionIsCheckedFirst() {
        org.mockito.Mockito.doThrow(new MarunthagamException(org.springframework.http.HttpStatus.FORBIDDEN,
                "COMMON_PERMISSION_DENIED", "no")).when(permissions).require("returns.sales.manage");
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "1", null)), null)),
                "COMMON_PERMISSION_DENIED", 403);
        verifyNoInteractions(writes, store, numbers, audit);
    }

    @Test
    void proRatesTheSoldLineAndSumsTheTotalsHalfUp() {
        invoiceWithLines("3", "0");
        when(reads.read(eq(tenant), any())).thenReturn(new SalesReturnService.ReturnDetail(UUID.randomUUID(), "SR/1",
                LocalDate.of(2026, 12, 8), branch, "Main", UUID.randomUUID(), null, "Asha", null, "DAMAGED",
                "Damaged", null, "DRAFT", "0", "0", "0", "0", "0", "0", "0", null, null, null, Instant.now(), 0,
                List.of(), null, false));
        asUser(() -> service.create(cmd(new NewLine(lineId, "1", "saleable")), null));
        ArgumentCaptor<SalesReturnWriteStore.NewReturn> header = ArgumentCaptor.forClass(SalesReturnWriteStore.NewReturn.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SalesReturnWriteStore.NewLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(writes).lockInvoice(tenant, invoiceId);
        verify(writes).insert(header.capture(), lines.capture());
        SalesReturnWriteStore.NewLine l = lines.getValue().get(0);
        assertThat(l.taxable()).isEqualTo(d("16.6667"));                 // the line's 50 x 1 / 3
        assertThat(l.cgst()).isEqualTo(d("1.0000"));                    // 3.0000 x 1 / 3
        assertThat(l.lineTotal()).isEqualTo(d("18.6667"));              // 56 / 3 = 18.66667 half up
        assertThat(l.restockState()).isEqualTo("SALEABLE");
        assertThat(header.getValue().returnNo()).isEqualTo("SR/26-27/00001");
        assertThat(header.getValue().returnDate()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(header.getValue().branchId()).isEqualTo(branch);
        assertThat(header.getValue().customerName()).isEqualTo("Asha");
        assertThat(header.getValue().grandTotal()).isEqualTo(d("18.6667"));
        assertThat(header.getValue().taxableTotal()).isEqualTo(d("16.6667"));
    }

    @Test
    void refusesMoreThanIsStillReturnable() {
        invoiceWithLines("5", "3");
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "2.0001", null)), null)),
                "RETURNS_QTY_EXCEEDS_SOLD", 422);
        verify(writes, never()).insert(any(), any());
        verify(numbers, never()).next(any(), any(), any(), any());
    }

    @Test
    void refusesBadRequestsBeforeTouchingTheInvoice() {
        invoiceWithLines("5", "0");
        assertCode(() -> asUser(() -> service.create(new NewReturn(null, "DAMAGED", null,
                List.of(new NewLine(lineId, "1", null))), null)), "RETURNS_SALES_INVOICE_REQUIRED", 400);
        assertCode(() -> asUser(() -> service.create(new NewReturn(invoiceId, "NOPE", null,
                List.of(new NewLine(lineId, "1", null))), null)), "RETURNS_SALES_REASON_INVALID", 400);
        assertCode(() -> asUser(() -> service.create(cmd(), null)), "RETURNS_SALES_LINES_REQUIRED", 400);
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "1", null),
                new NewLine(otherLineId, "1", null), new NewLine(UUID.randomUUID(), "1", null)), null)),
                "RETURNS_SALES_TOO_MANY_LINES", 400);
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(null, "1", null)), null)),
                "RETURNS_SALES_LINE_REQUIRED", 400);
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "1", null),
                new NewLine(lineId, "1", null)), null)), "RETURNS_SALES_DUPLICATE_LINE", 422);
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "0", null)), null)),
                "RETURNS_SALES_QTY_INVALID", 400);
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "1", "MAYBE")), null)),
                "RETURNS_SALES_RESTOCK_STATE_INVALID", 400);
        assertCode(() -> asUser(() -> service.create(new NewReturn(invoiceId, "DAMAGED", "x".repeat(501),
                List.of(new NewLine(lineId, "1", null))), null)), "RETURNS_SALES_NOTES_INVALID", 400);
        verify(writes, never()).insert(any(), any());
    }

    @Test
    void anInvoiceOfNoUsableBranchIsNotFoundAndALineOfAnotherInvoiceToo() {
        invoiceWithLines("5", "0");
        when(store.invoice(eq(tenant), eq(invoiceId), anyCollection())).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "1", null)), null)),
                "RETURNS_SALES_INVOICE_NOT_FOUND", 404);
        invoiceWithLines("5", "0");
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(otherLineId, "1", null)), null)),
                "RETURNS_SALES_LINE_NOT_ON_INVOICE", 404);
        when(branches.usable(tenant)).thenReturn(List.of());
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "1", null)), null)),
                "RETURNS_SALES_INVOICE_NOT_FOUND", 404);
    }

    @Test
    void noFinancialYearForTodayIsRefused() {
        invoiceWithLines("5", "0");
        when(years.on(branch, LocalDate.of(2026, 12, 8))).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "1", null)), null)),
                "RETURNS_SALES_NO_FINANCIAL_YEAR", 422);
        verify(numbers, never()).next(any(), any(), any(), any());
    }

    @Test
    void theSameKeyForADifferentInvoiceIsAMismatchAndTheSameOneReplays() {
        UUID key = UUID.randomUUID();
        UUID earlier = UUID.randomUUID();
        when(writes.idByIdempotencyKey(tenant, key)).thenReturn(Optional.of(earlier));
        var detail = new SalesReturnService.ReturnDetail(earlier, "SR/1", LocalDate.of(2026, 12, 8), branch, "Main",
                UUID.randomUUID(), null, "Asha", new SalesReturnService.InvoiceLink(invoiceId, "INV/1",
                        LocalDate.of(2026, 12, 1)), "DAMAGED", "Damaged", null, "DRAFT", "0", "0", "0", "0", "0", "0",
                "0", null, null, null, Instant.now(), 0, List.of(new SalesReturnService.ReturnLine(1, lineId,
                        UUID.randomUUID(), "Amoxicillin", null, null, "1", "1", "12", "1", "0", "0", "0", "1",
                        "PENDING", null)), null, false);
        when(reads.read(tenant, earlier)).thenReturn(detail);
        var replay = asUser(() -> service.create(cmd(new NewLine(lineId, "1", null)), key));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.salesReturn().id()).isEqualTo(earlier);
        assertCode(() -> asUser(() -> service.create(new NewReturn(UUID.randomUUID(), "DAMAGED", null,
                List.of(new NewLine(lineId, "1", null))), key)), "COMMON_IDEMPOTENCY_MISMATCH", 422);
        assertCode(() -> asUser(() -> service.create(cmd(new NewLine(lineId, "1", null),
                new NewLine(otherLineId, "1", null)), key)), "COMMON_IDEMPOTENCY_MISMATCH", 422);
        verify(writes, never()).insert(any(), any());
    }

    @Test
    void onlyADraftCanBeCancelledAndTheVersionMustMatch() {
        UUID id = UUID.randomUUID();
        when(writes.lock(tenant, id)).thenReturn(true);
        var posted = new SalesReturnService.ReturnDetail(id, "SR/1", LocalDate.of(2026, 12, 8), branch, "Main",
                UUID.randomUUID(), null, "Asha", null, "DAMAGED", "Damaged", null, "POSTED", "0", "0", "0", "0", "0",
                "0", "0", Instant.now(), null, null, Instant.now(), 3, List.of(), null, false);
        when(reads.read(tenant, id)).thenReturn(posted);
        assertCode(() -> asUser(() -> service.cancel(id, "Entered twice", "\"9\"")), "COMMON_VERSION_CONFLICT", 409);
        assertCode(() -> asUser(() -> service.cancel(id, "Entered twice", "\"3\"")),
                "RETURNS_SALES_NOT_CANCELLABLE", 409);
        when(writes.lock(tenant, id)).thenReturn(false);
        assertCode(() -> asUser(() -> service.cancel(id, "x", "\"3\"")), "RETURNS_SALES_RETURN_NOT_FOUND", 404);
        verify(writes, never()).cancel(any(), any(), any(), any(), any());
    }
}
