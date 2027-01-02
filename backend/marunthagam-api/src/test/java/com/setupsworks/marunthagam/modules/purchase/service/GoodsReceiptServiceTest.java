package com.setupsworks.marunthagam.modules.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.UserBranches;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceipt;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptLine;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules.Quantities;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseBranch;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptCancelRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptLineRequest;
import com.setupsworks.marunthagam.modules.purchase.mapper.GoodsReceiptMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseBranchRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseSupplierRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear.YearRef;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade.IssuedNumber;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/** The service's rules with every collaborator faked: order of checks, limits, idempotency, cancel, audit. */
class GoodsReceiptServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final UUID fy = UUID.randomUUID();
    private final UUID supplier = UUID.randomUUID();
    private final UUID itemA = UUID.randomUUID();
    private final UUID itemB = UUID.randomUUID();

    private final GoodsReceiptRepository receipts = mock(GoodsReceiptRepository.class);
    private final GoodsReceiptLineRepository lineRows = mock(GoodsReceiptLineRepository.class);
    private final PurchaseBranchRepository branchRows = mock(PurchaseBranchRepository.class);
    private final PurchaseSupplierRepository supplierRows = mock(PurchaseSupplierRepository.class);
    private final PurchaseItemRepository itemRows = mock(PurchaseItemRepository.class);
    private final GrnCheckRepository checks = mock(GrnCheckRepository.class);
    private final PurchaseBranch branchRow = mock(PurchaseBranch.class);
    private final PurchaseSupplier supplierRow = mock(PurchaseSupplier.class);
    private final SupplierLookup suppliers = mock(SupplierLookup.class);
    private final CatalogFacade catalog = mock(CatalogFacade.class);
    private final BranchDirectory branches = mock(BranchDirectory.class);
    private final UserBranches access = mock(UserBranches.class);
    private final BranchFiscalYear years = mock(BranchFiscalYear.class);
    private final NumberSeriesFacade numbers = mock(NumberSeriesFacade.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    private GoodsReceiptService service;

    @BeforeEach
    void setUp() {
        service = new GoodsReceiptService(receipts, lineRows, branchRows, supplierRows, itemRows,
                Mappers.getMapper(GoodsReceiptMapper.class), mock(ReceiptOrders.class), checks, suppliers, catalog,
                branches, access, years, numbers, audit, new GoodsReceiptProperties(2, 20), clock);
        when(branchRow.getId()).thenReturn(branch);
        when(supplierRow.getId()).thenReturn(supplier);
        when(branchRows.findByTenantIdAndId(tenant, branch)).thenReturn(Optional.of(branchRow));
        when(supplierRows.findByTenantIdAndId(tenant, supplier)).thenReturn(Optional.of(supplierRow));
        PurchaseItem a = mock(PurchaseItem.class);
        PurchaseItem b = mock(PurchaseItem.class);
        when(a.getId()).thenReturn(itemA);
        when(b.getId()).thenReturn(itemB);
        when(itemRows.findByTenantIdAndIdIn(eq(tenant), any())).thenReturn(List.of(a, b));
        when(receipts.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        when(suppliers.find(eq(tenant), eq(supplier))).thenReturn(
                Optional.of(new SupplierRef(supplier, "S1", "Alpha Distributors", null, true)));
        when(catalog.findItem(itemA)).thenReturn(Optional.of(new ItemRef(itemA, "Amoxicillin", true, false)));
        when(catalog.findItem(itemB)).thenReturn(Optional.of(new ItemRef(itemB, "Cetirizine", true, false)));
        when(branches.branches(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main", "MAIN", true)));
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of(branch));
        when(years.on(branch, TODAY)).thenReturn(
                Optional.of(new YearRef(fy, LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31))));
        when(numbers.next(branch, "GRN", fy, null)).thenReturn(new IssuedNumber(UUID.randomUUID(), "GRN/26-27/00001", 1));
    }

    private <T> T asUser(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static GoodsReceiptLineRequest line(UUID item, String batch, String received) {
        return new GoodsReceiptLineRequest(item, batch, null, TODAY.plusYears(2), "125.5", received, null, null, null,
                null, null);
    }

    private GoodsReceiptCreateRequest receipt(GoodsReceiptLineRequest... lines) {
        return note(supplier, null, " CH-1 ", TODAY, " note ", lines);
    }

    private static GoodsReceiptCreateRequest note(UUID supplierId, UUID branchId, String challanNo, LocalDate challanDate,
            String notes, GoodsReceiptLineRequest... lines) {
        return new GoodsReceiptCreateRequest(supplierId, branchId, challanNo, challanDate, notes, List.of(lines), null);
    }

    private GoodsReceipt saved(long version) {
        GoodsReceipt note = new GoodsReceipt(tenant, branchRow,
                new GoodsReceipt.Numbers(fy, "GRN/26-27/00001", TODAY),
                new GoodsReceipt.Content(supplierRow, "CH-1", null, null), null, user, Instant.EPOCH);
        ReflectionTestUtils.setField(note, "version", version);
        return note;
    }

    private static GoodsReceiptCancelRequest because(String reason) {
        return new GoodsReceiptCancelRequest(reason);
    }

    @Test
    void createsADraftWithParsedQuantitiesANumberAndAnAuditEntry() {
        GoodsReceiptLineRequest full = new GoodsReceiptLineRequest(itemA, " B-1 ", TODAY.minusMonths(2), TODAY.plusYears(2), "98.5", "10", "1", "2",
                null, "3", "  box dented ");

        var created = asUser(() -> service.create(receipt(full, line(itemB, "B-2", "5.5")), null));

        assertThat(created.replayed()).isFalse();
        ArgumentCaptor<GoodsReceipt> header = ArgumentCaptor.forClass(GoodsReceipt.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GoodsReceiptLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(receipts).saveAndFlush(header.capture());
        verify(lineRows).saveAllAndFlush(lines.capture());
        assertThat(header.getValue().getDocNo()).isEqualTo("GRN/26-27/00001");
        assertThat(header.getValue().getDocDate()).isEqualTo(TODAY);
        assertThat(header.getValue().getChallanNo()).isEqualTo("CH-1");
        assertThat(header.getValue().getNotes()).isEqualTo("note");
        assertThat(lines.getValue()).extracting(GoodsReceiptLine::getLineNo).containsExactly(1, 2);
        GoodsReceiptLine first = lines.getValue().get(0);
        assertThat(first.getItem().getId()).isEqualTo(itemA);
        assertThat(first.getBatchNo()).isEqualTo("B-1");
        assertThat(first.getReceivedQty()).isEqualTo(new BigDecimal("10.000"));
        assertThat(first.getFreeQty()).isEqualTo(new BigDecimal("1.000"));
        assertThat(first.getShortQty()).isEqualTo(new BigDecimal("2.000"));
        assertThat(first.getExcessQty()).isEqualTo(new BigDecimal("0.000")); // left out means 0
        assertThat(first.getDamagedQty()).isEqualTo(new BigDecimal("3.000"));
        assertThat(first.getMrp()).isEqualTo(new BigDecimal("98.5000"));
        assertThat(first.getNotes()).isEqualTo("box dented");
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().entityType()).isEqualTo(AuditEntity.GOODS_RECEIPT);
    }

    @Test
    void checksThatNeedNoDatabaseRunBeforeAnyLookupOrNumber() {
        assertCode(() -> service.create(receipt(line(itemA, "B", "1"), line(itemA, " b ", "2")), null),
                "PURCHASE_GRN_DUPLICATE_BATCH");
        assertCode(() -> service.create(receipt(line(itemA, "B", "0")), null), "PURCHASE_GRN_NOTHING_RECEIVED");
        assertCode(() -> service.create(receipt(), null), "PURCHASE_GRN_LINES_REQUIRED");
        assertCode(() -> service.create(receipt(line(itemA, "B", "1"), line(itemA, "C", "1"),
                line(itemB, "D", "1")), null), "PURCHASE_GRN_TOO_MANY_LINES"); // the limit (2 here) is configuration
        GoodsReceiptLineRequest noExpiry = new GoodsReceiptLineRequest(itemA, "B", null, null, "1", "1", null, null, null, null, null);
        assertCode(() -> service.create(receipt(noExpiry), null), "PURCHASE_GRN_EXPIRY_REQUIRED");
        GoodsReceiptCreateRequest badDate = note(supplier, null, null, TODAY.plusDays(1), null, line(itemA, "B", "1"));
        assertCode(() -> service.create(badDate, null), "PURCHASE_GRN_CHALLAN_DATE_INVALID");
        GoodsReceiptCreateRequest longChallan = note(supplier, null, "x".repeat(41), null, null, line(itemA, "B", "1"));
        assertCode(() -> service.create(longChallan, null), "PURCHASE_GRN_CHALLAN_NO_INVALID");
        verifyNoInteractions(numbers, suppliers);
        verify(receipts, never()).saveAndFlush(any());
    }

    @Test
    void sameMedicineWithADifferentBatchOrExpiryIsAllowedOnTheSameNote() {
        GoodsReceiptLineRequest otherExpiry = new GoodsReceiptLineRequest(itemA, "B", null, TODAY.plusYears(3), "1", "1", null, null, null, null, null);
        asUser(() -> service.create(receipt(line(itemA, "B", "1"), otherExpiry), null));
        verify(receipts).saveAndFlush(any());
    }

    @Test
    void refusesAnInactiveSupplierAnInactiveAndADiscontinuedMedicineBeforeTakingANumber() {
        when(suppliers.find(tenant, supplier)).thenReturn(
                Optional.of(new SupplierRef(supplier, "S1", "Alpha Distributors", null, false)));
        assertCode(() -> service.create(receipt(line(itemA, "B", "1")), null), "PURCHASE_GRN_SUPPLIER_INACTIVE");

        when(suppliers.find(tenant, supplier)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.create(receipt(line(itemA, "B", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PARTY_SUPPLIER_NOT_FOUND");
                    assertThat(e.status().value()).isEqualTo(404);
                });

        when(suppliers.find(tenant, supplier)).thenReturn(
                Optional.of(new SupplierRef(supplier, "S1", "Alpha Distributors", null, true)));
        when(catalog.findItem(itemA)).thenReturn(Optional.of(new ItemRef(itemA, "Old syrup", false, false)));
        assertCode(() -> service.create(receipt(line(itemA, "B", "1")), null), "PURCHASE_GRN_ITEM_INACTIVE");
        when(catalog.findItem(itemA)).thenReturn(Optional.of(new ItemRef(itemA, "Old syrup", true, true)));
        assertCode(() -> service.create(receipt(line(itemA, "B", "1")), null), "CATALOG_ITEM_DISCONTINUED");
        when(catalog.findItem(itemA)).thenReturn(Optional.empty());
        assertCode(() -> service.create(receipt(line(itemA, "B", "1")), null), "PURCHASE_GRN_ITEM_NOT_FOUND");
        verifyNoInteractions(numbers);
    }

    @Test
    void branchIsTheOnlyOneYouWorkAtOtherwiseYouMustChooseOneYouWorkAt() {
        UUID other = UUID.randomUUID();
        when(branches.branches(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main", "MAIN", true),
                new BranchSummary(other, "Second", "SEC", false)));
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of(branch, other));
        assertCode(() -> service.create(receipt(line(itemA, "B", "1")), null), "PURCHASE_GRN_BRANCH_REQUIRED");
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of(branch));
        GoodsReceiptCreateRequest wrong = note(supplier, other, null, null, null, line(itemA, "B", "1"));
        assertCode(() -> service.create(wrong, null), "PURCHASE_GRN_BRANCH_INVALID");
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of());
        assertCode(() -> service.create(receipt(line(itemA, "B", "1")), null), "PURCHASE_GRN_NO_BRANCH");
    }

    @Test
    void noFinancialYearForTodayStopsBeforeTheNumber() {
        when(years.on(branch, TODAY)).thenReturn(Optional.empty());
        assertCode(() -> service.create(receipt(line(itemA, "B", "1")), null), "PURCHASE_GRN_NO_FINANCIAL_YEAR");
        verifyNoInteractions(numbers);
    }

    @Test
    void theSameIdempotencyKeyReturnsTheFirstNoteAndAnotherSupplierOrLineCountIsAMismatch() {
        UUID key = UUID.randomUUID();
        GoodsReceipt first = saved(0);
        when(receipts.findByTenantIdAndIdempotencyKey(tenant, key)).thenReturn(Optional.of(first));
        when(lineRows.findLines(tenant, first.getId())).thenReturn(List.of(new GoodsReceiptLine(tenant, first.getId(), 1,
                mock(PurchaseItem.class), new GoodsReceiptLine.Content(itemA,
                        new GoodsReceiptLine.Batch("B", null, TODAY.plusYears(2), BigDecimal.TEN),
                        new Quantities(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                                BigDecimal.ZERO), null), user, Instant.EPOCH)));

        var replay = asUser(() -> service.create(receipt(line(itemA, "B", "1")), key));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.receipt().id()).isEqualTo(first.getId());
        verify(receipts, never()).saveAndFlush(any());
        verifyNoInteractions(numbers);

        GoodsReceiptCreateRequest otherSupplier = note(UUID.randomUUID(), null, null, null, null, line(itemA, "B", "1"));
        assertCode(() -> service.create(otherSupplier, key), "COMMON_IDEMPOTENCY_MISMATCH");
        assertCode(() -> service.create(receipt(line(itemA, "B", "1"), line(itemB, "B", "1")), key),
                "COMMON_IDEMPOTENCY_MISMATCH");
    }

    @Test
    void cancelNeedsTheCurrentVersionAReasonAndADraft() {
        GoodsReceipt draft = saved(2);
        when(receipts.findForUpdate(tenant, draft.getId())).thenReturn(Optional.of(draft));
        assertCode(() -> service.cancel(draft.getId(), because("r"), 9), "COMMON_VERSION_CONFLICT");
        for (String bad : new String[] { null, "", "   ", "x".repeat(201) }) {
            assertCode(() -> service.cancel(draft.getId(), because(bad), 2), "PURCHASE_GRN_REASON_INVALID");
        }
        assertThat(draft.getStatus()).isEqualTo(GoodsReceiptStatus.DRAFT);

        var cancelled = asUser(() -> service.cancel(draft.getId(), because("  Wrong supplier "), 2));

        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        assertThat(cancelled.cancelReason()).isEqualTo("Wrong supplier");
        assertThat(draft.getUpdatedBy()).isEqualTo(user);
        verify(audit).record(any(AuditEvent.class));

        assertCode(() -> service.cancel(draft.getId(), because("again"), 2), "PURCHASE_GRN_NOT_CANCELLABLE");
    }

    @Test
    void unknownNoteIsNotFound() {
        UUID id = UUID.randomUUID();
        when(receipts.findForUpdate(tenant, id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.cancel(id, because("r"), 0))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_GRN_NOT_FOUND");
                    assertThat(e.status().value()).isEqualTo(404);
                });

    }

    @Test
    void listRejectsAShortSearchABadStatusAndABackwardsDateRange() {
        var none = new GoodsReceiptFilter(null, null, null, "a", null, null);
        assertCode(() -> service.list(none, 0, 25), "PURCHASE_SEARCH_TOO_SHORT");
        var badStatus = new GoodsReceiptFilter("POSTED", null, null, null, null, null);
        assertCode(() -> service.list(badStatus, 0, 25), "PURCHASE_GRN_STATUS_INVALID");
        var range = new GoodsReceiptFilter(null, null, null, null, TODAY, TODAY.minusDays(1));
        assertCode(() -> service.list(range, 0, 25), "PURCHASE_GRN_DATE_RANGE_INVALID");
    }

    private void assertCode(java.util.function.Supplier<?> call, String code) {
        assertThatThrownBy(() -> asUser(call)).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
}
