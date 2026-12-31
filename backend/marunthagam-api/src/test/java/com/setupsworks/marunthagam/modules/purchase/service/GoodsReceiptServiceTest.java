package com.setupsworks.marunthagam.modules.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptStore;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptStore.Header;
import com.setupsworks.marunthagam.modules.purchase.service.GoodsReceiptService.NewLine;
import com.setupsworks.marunthagam.modules.purchase.service.GoodsReceiptService.NewReceipt;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear.YearRef;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade.IssuedNumber;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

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

    private final GoodsReceiptStore store = mock(GoodsReceiptStore.class);
    private final SupplierLookup suppliers = mock(SupplierLookup.class);
    private final CatalogFacade catalog = mock(CatalogFacade.class);
    private final BranchDirectory branches = mock(BranchDirectory.class);
    private final UserBranches access = mock(UserBranches.class);
    private final BranchFiscalYear years = mock(BranchFiscalYear.class);
    private final NumberSeriesFacade numbers = mock(NumberSeriesFacade.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    private GoodsReceiptService service;

    @BeforeEach
    void setUp() {
        service = new GoodsReceiptService(store, mock(ReceiptOrders.class), org.mockito.Mockito.mock(
                com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckStore.class), suppliers, catalog, branches, access, years, numbers, permissions,
                audit, new GoodsReceiptProperties(2, 20), clock);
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

    private static NewLine line(UUID item, String batch, String received) {
        return new NewLine(item, batch, null, TODAY.plusYears(2), "125.5", received, null, null, null, null, null);
    }

    private NewReceipt receipt(NewLine... lines) {
        return new NewReceipt(supplier, null, " CH-1 ", TODAY, " note ", List.of(lines));
    }

    private Header header(String status, long version, int lines) {
        return new Header(UUID.randomUUID(), branch, "Main", fy, "GRN/26-27/00001", TODAY, supplier, "S1",
                "Alpha Distributors", "CH-1", null, null, status, null, null, Instant.EPOCH, version, lines,
                new BigDecimal("10.000"), new BigDecimal("0.000"));
    }

    private void stubSaved(UUID id, Header saved) {
        when(store.insert(any(), any())).thenReturn(id);
        when(store.find(eq(tenant), eq(id), anyBoolean())).thenReturn(Optional.of(saved));
        when(store.lines(eq(tenant), eq(id))).thenReturn(List.of());
    }

    @Test
    void createsADraftWithParsedQuantitiesANumberAndAnAuditEntry() {
        UUID id = UUID.randomUUID();
        stubSaved(id, header("DRAFT", 0, 2));
        NewLine full = new NewLine(itemA, " B-1 ", TODAY.minusMonths(2), TODAY.plusYears(2), "98.5", "10", "1", "2",
                null, "3", "  box dented ");

        var created = asUser(() -> service.create(receipt(full, line(itemB, "B-2", "5.5")), null));

        assertThat(created.replayed()).isFalse();
        ArgumentCaptor<GoodsReceiptStore.NewReceipt> header = ArgumentCaptor.forClass(GoodsReceiptStore.NewReceipt.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GoodsReceiptStore.NewLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(store).insert(header.capture(), lines.capture());
        assertThat(header.getValue().docNo()).isEqualTo("GRN/26-27/00001");
        assertThat(header.getValue().docDate()).isEqualTo(TODAY);
        assertThat(header.getValue().challanNo()).isEqualTo("CH-1");
        assertThat(header.getValue().notes()).isEqualTo("note");
        GoodsReceiptStore.NewLine first = lines.getValue().get(0);
        assertThat(first.batchNo()).isEqualTo("B-1");
        assertThat(first.receivedQty()).isEqualTo(new BigDecimal("10.000"));
        assertThat(first.freeQty()).isEqualTo(new BigDecimal("1.000"));
        assertThat(first.shortQty()).isEqualTo(new BigDecimal("2.000"));
        assertThat(first.excessQty()).isEqualTo(new BigDecimal("0.000")); // left out means 0
        assertThat(first.damagedQty()).isEqualTo(new BigDecimal("3.000"));
        assertThat(first.mrp()).isEqualTo(new BigDecimal("98.5000"));
        assertThat(first.notes()).isEqualTo("box dented");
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
        NewLine noExpiry = new NewLine(itemA, "B", null, null, "1", "1", null, null, null, null, null);
        assertCode(() -> service.create(receipt(noExpiry), null), "PURCHASE_GRN_EXPIRY_REQUIRED");
        NewReceipt badDate = new NewReceipt(supplier, null, null, TODAY.plusDays(1), null, List.of(line(itemA, "B", "1")));
        assertCode(() -> service.create(badDate, null), "PURCHASE_GRN_CHALLAN_DATE_INVALID");
        NewReceipt longChallan = new NewReceipt(supplier, null, "x".repeat(41), null, null, List.of(line(itemA, "B", "1")));
        assertCode(() -> service.create(longChallan, null), "PURCHASE_GRN_CHALLAN_NO_INVALID");
        verifyNoInteractions(numbers, suppliers);
        verify(store, never()).insert(any(), any());
    }

    @Test
    void sameMedicineWithADifferentBatchOrExpiryIsAllowedOnTheSameNote() {
        UUID id = UUID.randomUUID();
        stubSaved(id, header("DRAFT", 0, 2));
        NewLine otherExpiry = new NewLine(itemA, "B", null, TODAY.plusYears(3), "1", "1", null, null, null, null, null);
        asUser(() -> service.create(receipt(line(itemA, "B", "1"), otherExpiry), null));
        verify(store).insert(any(), any());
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
        NewReceipt wrong = new NewReceipt(supplier, other, null, null, null, List.of(line(itemA, "B", "1")));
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
        Header first = header("DRAFT", 0, 1);
        when(store.findByIdempotencyKey(tenant, key)).thenReturn(Optional.of(first));
        when(store.lines(tenant, first.id())).thenReturn(List.of());

        var replay = asUser(() -> service.create(receipt(line(itemA, "B", "1")), key));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.receipt().id()).isEqualTo(first.id());
        verify(store, never()).insert(any(), any());
        verifyNoInteractions(numbers);

        NewReceipt otherSupplier = new NewReceipt(UUID.randomUUID(), null, null, null, null, List.of(line(itemA, "B", "1")));
        assertCode(() -> service.create(otherSupplier, key), "COMMON_IDEMPOTENCY_MISMATCH");
        assertCode(() -> service.create(receipt(line(itemA, "B", "1"), line(itemB, "B", "1")), key),
                "COMMON_IDEMPOTENCY_MISMATCH");
    }

    @Test
    void cancelNeedsTheCurrentVersionAReasonAndADraft() {
        Header draft = header("DRAFT", 2, 1);
        when(store.find(tenant, draft.id(), true)).thenReturn(Optional.of(draft));
        when(store.find(tenant, draft.id(), false)).thenReturn(Optional.of(header("CANCELLED", 3, 1)));
        when(store.lines(tenant, draft.id())).thenReturn(List.of());

        assertThatThrownBy(() -> asUser(() -> service.cancel(draft.id(), "r", null))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.status().value()).isEqualTo(428));
        assertCode(() -> service.cancel(draft.id(), "r", "\"9\""), "COMMON_VERSION_CONFLICT");
        for (String bad : new String[] { null, "", "   ", "x".repeat(201) }) {
            assertCode(() -> service.cancel(draft.id(), bad, "\"2\""), "PURCHASE_GRN_REASON_INVALID");
        }
        verify(store, never()).markCancelled(any(), any(), any(), any(), any());

        var cancelled = asUser(() -> service.cancel(draft.id(), "  Wrong supplier ", "\"2\""));
        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        verify(store).markCancelled(eq(tenant), eq(draft.id()), eq("Wrong supplier"), eq(user), any());
        verify(audit).record(any(AuditEvent.class));

        Header done = header("CANCELLED", 3, 1);
        when(store.find(tenant, done.id(), true)).thenReturn(Optional.of(done));
        assertCode(() -> service.cancel(done.id(), "again", "\"3\""), "PURCHASE_GRN_NOT_CANCELLABLE");
    }

    @Test
    void unknownNoteIsNotFoundAndNoPermissionStopsEverything() {
        UUID id = UUID.randomUUID();
        when(store.find(tenant, id, true)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.cancel(id, "r", "\"0\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_GRN_NOT_FOUND");
                    assertThat(e.status().value()).isEqualTo(404);
                });

        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require(GoodsReceiptService.MANAGE);
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require(GoodsReceiptService.VIEW);
        UUID untouched = UUID.randomUUID();
        assertThatThrownBy(() -> asUser(() -> service.create(receipt(line(itemA, "B", "1")), null)))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.cancel(untouched, "r", "\"0\""))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.get(untouched))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.options())).isInstanceOf(MarunthagamException.class);
        verify(store, never()).find(any(), eq(untouched), anyBoolean());
    }

    @Test
    void listRejectsAShortSearchABadStatusAndABackwardsDateRange() {
        var none = new GoodsReceiptService.Filters(null, null, null, "a", null, null);
        assertCode(() -> service.list(none, 0, 25), "PURCHASE_SEARCH_TOO_SHORT");
        var badStatus = new GoodsReceiptService.Filters("POSTED", null, null, null, null, null);
        assertCode(() -> service.list(badStatus, 0, 25), "PURCHASE_GRN_STATUS_INVALID");
        var range = new GoodsReceiptService.Filters(null, null, null, null, TODAY, TODAY.minusDays(1));
        assertCode(() -> service.list(range, 0, 25), "PURCHASE_GRN_DATE_RANGE_INVALID");
    }

    private void assertCode(java.util.function.Supplier<?> call, String code) {
        assertThatThrownBy(() -> asUser(call)).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
}
