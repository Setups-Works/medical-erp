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
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderStore.Header;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderService.NewLine;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderService.NewOrder;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup.FinancialYearRef;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade.IssuedNumber;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The service's rules with every collaborator faked: order of checks, limits, idempotency, status changes, audit. */
class PurchaseOrderServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final UUID fy = UUID.randomUUID();
    private final UUID supplier = UUID.randomUUID();
    private final UUID itemA = UUID.randomUUID();
    private final UUID itemB = UUID.randomUUID();

    private final PurchaseOrderStore store = mock(PurchaseOrderStore.class);
    private final SupplierLookup suppliers = mock(SupplierLookup.class);
    private final CatalogFacade catalog = mock(CatalogFacade.class);
    private final BranchDirectory branches = mock(BranchDirectory.class);
    private final BranchAccess access = mock(BranchAccess.class);
    private final FinancialYearLookup years = mock(FinancialYearLookup.class);
    private final NumberSeriesFacade numbers = mock(NumberSeriesFacade.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    private final com.setupsworks.marunthagam.modules.approval.api.ApprovalGate approvals = mock(com.setupsworks.marunthagam.modules.approval.api.ApprovalGate.class);
    private final com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock prohibited = mock(com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock.class);
    private PurchaseOrderService service;

    @BeforeEach
    void setUp() {
        service = new PurchaseOrderService(store, suppliers, catalog, branches, access, years, numbers, permissions,
                audit, new PurchaseOrderProperties(2), clock, approvals, event -> { }, prohibited);
        when(approvals.check(any(), any(), any(), any(), any(), any(), any())).thenReturn(
                new com.setupsworks.marunthagam.modules.approval.api.ApprovalGate.Result(com.setupsworks.marunthagam.modules.approval.api.ApprovalGate.Outcome.NOT_REQUIRED, null));
        when(suppliers.find(eq(tenant), eq(supplier))).thenReturn(
                Optional.of(new SupplierRef(supplier, "S1", "Alpha Distributors", null, true)));
        when(catalog.findItem(itemA)).thenReturn(Optional.of(new ItemRef(itemA, "Amoxicillin", true, false)));
        when(catalog.findItem(itemB)).thenReturn(Optional.of(new ItemRef(itemB, "Cetirizine", true, false)));
        when(branches.branches(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main", "MAIN", true)));
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of(branch));
        when(years.forBranchOn(branch, TODAY)).thenReturn(
                Optional.of(new FinancialYearRef(fy, LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31))));
        when(numbers.next(branch, "PO", fy, null)).thenReturn(new IssuedNumber(UUID.randomUUID(), "PO/26-27/00001", 1));
    }

    private <T> T asUser(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static NewLine line(UUID item, String qty, String rate) {
        return new NewLine(item, qty, rate);
    }

    private NewOrder order(NewLine... lines) {
        return new NewOrder(supplier, null, null, " note ", List.of(lines));
    }

    private Header header(String status, long version, int lines) {
        return new Header(UUID.randomUUID(), branch, "Main", fy, "PO/26-27/00001", TODAY, supplier, "S1",
                "Alpha Distributors", null, null, status, new BigDecimal("125.0000"), null, null, null,
                Instant.EPOCH, version, lines);
    }

    private void stubSaved(UUID id, Header saved) {
        when(store.insert(any(), any())).thenReturn(id);
        when(store.find(eq(tenant), eq(id), anyBoolean())).thenReturn(Optional.of(saved));
        when(store.lines(eq(tenant), eq(id))).thenReturn(List.of());
    }

    /** CAT-12: refused when it is written, and again when a draft from before the notice is issued. */
    @Test
    void aBannedMedicineCantBeOrderedNorIssuedFromAnOlderDraft() {
        when(prohibited.active(eq(tenant), any())).thenReturn(List.of(
                new com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock.Entry(itemA, "Amoxicillin", null, "BANNED", "TEST 1")));
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "10", "12.5")), null))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_ITEM_PROHIBITED"));
        Header draft = header("DRAFT", 0, 1);
        when(store.find(tenant, draft.id(), true)).thenReturn(Optional.of(draft));
        assertThatThrownBy(() -> asUser(() -> service.issue(draft.id(), "\"0\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_ITEM_PROHIBITED"));
        verify(store, org.mockito.Mockito.never()).markIssued(any(), any(), any(), any());
    }

    @Test
    void createsADraftWithWorkedOutAmountsANumberAndAnAuditEntry() {
        UUID id = UUID.randomUUID();
        Header saved = new Header(id, branch, "Main", fy, "PO/26-27/00001", TODAY, supplier, "S1",
                "Alpha Distributors", null, "note", "DRAFT", new BigDecimal("133.3333"), null, null, null,
                Instant.EPOCH, 0, 2);
        stubSaved(id, saved);

        var created = asUser(() -> service.create(order(line(itemA, "10", "12.5"), line(itemB, "2.5", "3.3333")), null));

        assertThat(created.replayed()).isFalse();
        ArgumentCaptor<PurchaseOrderStore.NewOrder> header = ArgumentCaptor.forClass(PurchaseOrderStore.NewOrder.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PurchaseOrderStore.NewLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(store).insert(header.capture(), lines.capture());
        assertThat(header.getValue().docNo()).isEqualTo("PO/26-27/00001");
        assertThat(header.getValue().docDate()).isEqualTo(TODAY);
        assertThat(header.getValue().notes()).isEqualTo("note");
        assertThat(header.getValue().subtotal()).isEqualTo(new BigDecimal("133.3333"));
        assertThat(lines.getValue()).extracting(PurchaseOrderStore.NewLine::amount)
                .containsExactly(new BigDecimal("125.0000"), new BigDecimal("8.3333"));
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().entityType()).isEqualTo(AuditEntity.PURCHASE_ORDER);
    }

    @Test
    void checksThatNeedNoDatabaseRunBeforeAnyLookupOrNumber() {
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1"), line(itemA, "2", "2")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_ORDER_DUPLICATE_ITEM");
                    assertThat(e.status().value()).isEqualTo(422);
                    assertThat(e.properties()).containsEntry("field", "lines[1].itemId");
                });
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "0", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_QTY_INVALID"));
        assertThatThrownBy(() -> asUser(() -> service.create(order(), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_LINES_REQUIRED"));
        // The limit comes from configuration (2 here), not from code.
        assertThatThrownBy(() -> asUser(() -> service.create(
                order(line(itemA, "1", "1"), line(itemB, "1", "1"), line(UUID.randomUUID(), "1", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_TOO_MANY_LINES"));
        verifyNoInteractions(numbers, suppliers);
        verify(store, never()).insert(any(), any());
    }

    @Test
    void refusesAnInactiveSupplierAnInactiveAndADiscontinuedMedicineBeforeTakingANumber() {
        when(suppliers.find(tenant, supplier)).thenReturn(
                Optional.of(new SupplierRef(supplier, "S1", "Alpha Distributors", null, false)));
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_SUPPLIER_INACTIVE"));

        when(suppliers.find(tenant, supplier)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PARTY_SUPPLIER_NOT_FOUND");
                    assertThat(e.status().value()).isEqualTo(404);
                });

        when(suppliers.find(tenant, supplier)).thenReturn(
                Optional.of(new SupplierRef(supplier, "S1", "Alpha Distributors", null, true)));
        when(catalog.findItem(itemA)).thenReturn(Optional.of(new ItemRef(itemA, "Old syrup", false, false)));
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_ITEM_INACTIVE"));
        when(catalog.findItem(itemA)).thenReturn(Optional.of(new ItemRef(itemA, "Old syrup", true, true)));
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("CATALOG_ITEM_DISCONTINUED"));
        verifyNoInteractions(numbers);
    }

    @Test
    void expectedDateBeforeTodayIsRefused() {
        NewOrder cmd = new NewOrder(supplier, null, TODAY.minusDays(1), null, List.of(line(itemA, "1", "1")));
        assertThatThrownBy(() -> asUser(() -> service.create(cmd, null))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_EXPECTED_DATE_INVALID"));
        verifyNoInteractions(numbers);
    }

    @Test
    void branchIsTheOnlyOneYouWorkAtOtherwiseYouMustChooseOneYouWorkAt() {
        UUID other = UUID.randomUUID();
        when(branches.branches(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main", "MAIN", true),
                new BranchSummary(other, "Second", "SEC", false)));
        // Works at both: must choose.
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of(branch, other));
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_BRANCH_REQUIRED"));
        // Works at one only: asking for the other is refused.
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of(branch));
        NewOrder wrong = new NewOrder(supplier, other, null, null, List.of(line(itemA, "1", "1")));
        assertThatThrownBy(() -> asUser(() -> service.create(wrong, null))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_BRANCH_INVALID"));
        // Works at none.
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of());
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NO_BRANCH"));
    }

    @Test
    void noFinancialYearForTodayStopsBeforeTheNumber() {
        when(years.forBranchOn(branch, TODAY)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NO_FINANCIAL_YEAR"));
        verifyNoInteractions(numbers);
    }

    @Test
    void theSameIdempotencyKeyReturnsTheFirstOrderAndAnotherSupplierIsAMismatch() {
        UUID key = UUID.randomUUID();
        Header first = header("DRAFT", 0, 1);
        when(store.findByIdempotencyKey(tenant, key)).thenReturn(Optional.of(first));
        when(store.lines(tenant, first.id())).thenReturn(List.of());

        var replay = asUser(() -> service.create(order(line(itemA, "1", "1")), key));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.order().id()).isEqualTo(first.id());
        verify(store, never()).insert(any(), any());
        verifyNoInteractions(numbers);

        NewOrder other = new NewOrder(UUID.randomUUID(), null, null, null, List.of(line(itemA, "1", "1")));
        assertThatThrownBy(() -> asUser(() -> service.create(other, key))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("COMMON_IDEMPOTENCY_MISMATCH"));
    }

    @Test
    void issueNeedsTheCurrentVersionADraftAndAnActiveSupplier() {
        Header draft = header("DRAFT", 3, 1);
        when(store.find(tenant, draft.id(), true)).thenReturn(Optional.of(draft));
        when(store.find(tenant, draft.id(), false)).thenReturn(Optional.of(header("ISSUED", 4, 1)));
        when(store.lines(tenant, draft.id())).thenReturn(List.of());

        assertThatThrownBy(() -> asUser(() -> service.issue(draft.id(), null))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.status().value()).isEqualTo(428));
        assertThatThrownBy(() -> asUser(() -> service.issue(draft.id(), "\"2\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        verify(store, never()).markIssued(any(), any(), any(), any());

        var issued = asUser(() -> service.issue(draft.id(), "\"3\""));
        assertThat(issued.status()).isEqualTo("ISSUED");
        verify(store).markIssued(eq(tenant), eq(draft.id()), eq(user), any());
        verify(audit).record(any(AuditEvent.class));
    }

    @Test
    void issueRefusesAnOrderThatIsNotADraftHasNoLinesOrWhoseSupplierWentInactive() {
        Header issued = header("ISSUED", 1, 1);
        when(store.find(tenant, issued.id(), true)).thenReturn(Optional.of(issued));
        assertThatThrownBy(() -> asUser(() -> service.issue(issued.id(), "\"1\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NOT_DRAFT"));

        Header empty = header("DRAFT", 0, 0);
        when(store.find(tenant, empty.id(), true)).thenReturn(Optional.of(empty));
        assertThatThrownBy(() -> asUser(() -> service.issue(empty.id(), "\"0\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NO_LINES"));

        Header draft = header("DRAFT", 0, 1);
        when(store.find(tenant, draft.id(), true)).thenReturn(Optional.of(draft));
        when(suppliers.find(tenant, supplier)).thenReturn(
                Optional.of(new SupplierRef(supplier, "S1", "Alpha Distributors", null, false)));
        assertThatThrownBy(() -> asUser(() -> service.issue(draft.id(), "\"0\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_SUPPLIER_INACTIVE"));
        verify(store, never()).markIssued(any(), any(), any(), any());
    }

    @Test
    void cancelNeedsAReasonOfLimitedLengthAndAnOrderThatIsNotAlreadyCancelled() {
        Header issued = header("ISSUED", 2, 1);
        when(store.find(tenant, issued.id(), true)).thenReturn(Optional.of(issued));
        when(store.find(tenant, issued.id(), false)).thenReturn(Optional.of(header("CANCELLED", 3, 1)));
        when(store.lines(tenant, issued.id())).thenReturn(List.of());

        for (String bad : new String[] { null, "", "   ", "x".repeat(201) }) {
            assertThatThrownBy(() -> asUser(() -> service.cancel(issued.id(), bad, "\"2\""))).isInstanceOfSatisfying(
                    MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_REASON_INVALID"));
        }
        verify(store, never()).markCancelled(any(), any(), any(), any(), any());

        var cancelled = asUser(() -> service.cancel(issued.id(), "  Supplier out of stock ", "\"2\""));
        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        verify(store).markCancelled(eq(tenant), eq(issued.id()), eq("Supplier out of stock"), eq(user), any());

        Header done = header("CANCELLED", 3, 1);
        when(store.find(tenant, done.id(), true)).thenReturn(Optional.of(done));
        assertThatThrownBy(() -> asUser(() -> service.cancel(done.id(), "again", "\"3\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NOT_CANCELLABLE"));
    }

    @Test
    void unknownOrderIsNotFoundAndNoPermissionStopsEverything() {
        UUID id = UUID.randomUUID();
        when(store.find(tenant, id, true)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.issue(id, "\"0\""))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NOT_FOUND");
                    assertThat(e.status().value()).isEqualTo(404);
                });

        doThrow(new MarunthagamException(org.springframework.http.HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require(PurchaseOrderService.MANAGE);
        doThrow(new MarunthagamException(org.springframework.http.HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require(PurchaseOrderService.VIEW);
        UUID untouched = UUID.randomUUID();
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "1", "1")), null)))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.issue(untouched, "\"0\""))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.cancel(untouched, "r", "\"0\""))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.get(untouched))).isInstanceOf(MarunthagamException.class);
        verify(store, never()).find(any(), eq(untouched), anyBoolean());
    }

    @Test
    void listRejectsAShortSearchABadStatusAndABackwardsDateRange() {
        var none = new PurchaseOrderService.Filters(null, null, null, "a", null, null);
        assertThatThrownBy(() -> asUser(() -> service.list(none, 0, 25))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("PURCHASE_SEARCH_TOO_SHORT"));
        var badStatus = new PurchaseOrderService.Filters("SHIPPED", null, null, null, null, null);
        assertThatThrownBy(() -> asUser(() -> service.list(badStatus, 0, 25))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_STATUS_INVALID"));
        var range = new PurchaseOrderService.Filters(null, null, null, null, TODAY, TODAY.minusDays(1));
        assertThatThrownBy(() -> asUser(() -> service.list(range, 0, 25))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_DATE_RANGE_INVALID"));
    }
}
