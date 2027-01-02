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
import java.util.ArrayList;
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
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseBranch;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrder;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderLine;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderCancelRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderLineRequest;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseOrderMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseBranchRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseSupplierRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup.FinancialYearRef;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade.IssuedNumber;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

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

    private final PurchaseOrderRepository orders = mock(PurchaseOrderRepository.class);
    private final PurchaseOrderLineRepository lineRows = mock(PurchaseOrderLineRepository.class);
    private final PurchaseBranchRepository branchRows = mock(PurchaseBranchRepository.class);
    private final PurchaseSupplierRepository supplierRows = mock(PurchaseSupplierRepository.class);
    private final PurchaseBranch branchRow = mock(PurchaseBranch.class);
    private final PurchaseSupplier supplierRow = mock(PurchaseSupplier.class);
    private final SupplierLookup suppliers = mock(SupplierLookup.class);
    private final CatalogFacade catalog = mock(CatalogFacade.class);
    private final BranchDirectory branches = mock(BranchDirectory.class);
    private final BranchAccess access = mock(BranchAccess.class);
    private final FinancialYearLookup years = mock(FinancialYearLookup.class);
    private final NumberSeriesFacade numbers = mock(NumberSeriesFacade.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    private final com.setupsworks.marunthagam.modules.approval.api.ApprovalGate approvals = mock(com.setupsworks.marunthagam.modules.approval.api.ApprovalGate.class);
    private final com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock prohibited = mock(com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock.class);
    private PurchaseOrderService service;

    @BeforeEach
    void setUp() {
        service = new PurchaseOrderService(orders, lineRows, branchRows, supplierRows,
                Mappers.getMapper(PurchaseOrderMapper.class), suppliers, catalog, branches, access, years, numbers, audit, new PurchaseOrderProperties(2), clock, approvals, event -> { }, prohibited);
        when(approvals.check(any(), any(), any(), any(), any(), any(), any())).thenReturn(
                new com.setupsworks.marunthagam.modules.approval.api.ApprovalGate.Result(com.setupsworks.marunthagam.modules.approval.api.ApprovalGate.Outcome.NOT_REQUIRED, null));
        when(branchRow.getId()).thenReturn(branch);
        when(supplierRow.getId()).thenReturn(supplier);
        when(supplierRow.getName()).thenReturn("Alpha Distributors");
        when(branchRows.findByTenantIdAndId(tenant, branch)).thenReturn(Optional.of(branchRow));
        when(supplierRows.findByTenantIdAndId(tenant, supplier)).thenReturn(Optional.of(supplierRow));
        when(orders.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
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

    private static PurchaseOrderLineRequest line(UUID item, String qty, String rate) {
        return new PurchaseOrderLineRequest(item, qty, rate);
    }

    private PurchaseOrderCreateRequest order(PurchaseOrderLineRequest... lines) {
        return new PurchaseOrderCreateRequest(supplier, null, null, " note ", List.of(lines));
    }

    /** An order with its status and version as the database would have them. */
    private PurchaseOrder saved(PurchaseOrderStatus status, long version, int lines) {
        PurchaseOrder order = new PurchaseOrder(tenant, branchRow,
                new PurchaseOrder.Numbers(fy, "PO/26-27/00001", TODAY),
                new PurchaseOrder.Content(supplierRow, null, null, new BigDecimal("125.0000")), null, user, Instant.EPOCH);
        ReflectionTestUtils.setField(order, "status", status);
        ReflectionTestUtils.setField(order, "version", version);
        List<PurchaseOrderLineRepository.LineRow> rows = new ArrayList<>();
        for (int i = 0; i < lines; i++) {
            var row = mock(PurchaseOrderLineRepository.LineRow.class);
            when(row.getItemId()).thenReturn(itemA);
            rows.add(row);
        }
        when(orders.findForUpdate(tenant, order.getId())).thenReturn(Optional.of(order));
        when(lineRows.findLines(tenant, order.getId())).thenReturn(rows);
        return order;
    }

    /** CAT-12: refused when it is written, and again when a draft from before the notice is issued. */
    @Test
    void aBannedMedicineCantBeOrderedNorIssuedFromAnOlderDraft() {
        when(prohibited.active(eq(tenant), any())).thenReturn(List.of(
                new com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock.Entry(itemA, "Amoxicillin", null, "BANNED", "TEST 1")));
        assertThatThrownBy(() -> asUser(() -> service.create(order(line(itemA, "10", "12.5")), null))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_ITEM_PROHIBITED"));
        PurchaseOrder draft = saved(PurchaseOrderStatus.DRAFT, 0, 1);
        assertThatThrownBy(() -> asUser(() -> service.issue(draft.getId(), 0))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_ITEM_PROHIBITED"));
        assertThat(draft.getStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
    }

    @Test
    void createsADraftWithWorkedOutAmountsANumberAndAnAuditEntry() {
        var created = asUser(() -> service.create(order(line(itemA, "10", "12.5"), line(itemB, "2.5", "3.3333")), null));

        assertThat(created.replayed()).isFalse();
        ArgumentCaptor<PurchaseOrder> order = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(orders).saveAndFlush(order.capture());
        assertThat(order.getValue().getDocNo()).isEqualTo("PO/26-27/00001");
        assertThat(order.getValue().getDocDate()).isEqualTo(TODAY);
        assertThat(order.getValue().getNotes()).isEqualTo("note");
        assertThat(order.getValue().getSubtotal()).isEqualTo(new BigDecimal("133.3333"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PurchaseOrderLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(lineRows).saveAllAndFlush(lines.capture());
        assertThat(lines.getValue()).extracting("amount")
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
        verify(orders, never()).saveAndFlush(any());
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
        PurchaseOrderCreateRequest cmd = new PurchaseOrderCreateRequest(supplier, null, TODAY.minusDays(1), null, List.of(line(itemA, "1", "1")));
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
        PurchaseOrderCreateRequest wrong = new PurchaseOrderCreateRequest(supplier, other, null, null, List.of(line(itemA, "1", "1")));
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
        PurchaseOrder first = saved(PurchaseOrderStatus.DRAFT, 0, 0);
        when(orders.findByTenantIdAndIdempotencyKey(tenant, key)).thenReturn(Optional.of(first));

        var replay = asUser(() -> service.create(order(line(itemA, "1", "1")), key));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.order().id()).isEqualTo(first.getId());
        verify(orders, never()).saveAndFlush(any());
        verifyNoInteractions(numbers);

        PurchaseOrderCreateRequest other = new PurchaseOrderCreateRequest(UUID.randomUUID(), null, null, null, List.of(line(itemA, "1", "1")));
        assertThatThrownBy(() -> asUser(() -> service.create(other, key))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("COMMON_IDEMPOTENCY_MISMATCH"));
    }

    @Test
    void issueNeedsTheCurrentVersionADraftAndAnActiveSupplier() {
        PurchaseOrder draft = saved(PurchaseOrderStatus.DRAFT, 3, 1);

        assertThatThrownBy(() -> asUser(() -> service.issue(draft.getId(), 2))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        assertThat(draft.getStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);

        var issued = asUser(() -> service.issue(draft.getId(), 3));
        assertThat(issued.status()).isEqualTo("ISSUED");
        assertThat(draft.getIssuedAt()).isEqualTo(clock.instant());
        verify(audit).record(any(AuditEvent.class));
    }

    @Test
    void issueRefusesAnOrderThatIsNotADraftHasNoLinesOrWhoseSupplierWentInactive() {
        PurchaseOrder issued = saved(PurchaseOrderStatus.ISSUED, 1, 1);
        assertThatThrownBy(() -> asUser(() -> service.issue(issued.getId(), 1))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NOT_DRAFT"));

        PurchaseOrder empty = saved(PurchaseOrderStatus.DRAFT, 0, 0);
        assertThatThrownBy(() -> asUser(() -> service.issue(empty.getId(), 0))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NO_LINES"));

        PurchaseOrder draft = saved(PurchaseOrderStatus.DRAFT, 0, 1);
        when(suppliers.find(tenant, supplier)).thenReturn(
                Optional.of(new SupplierRef(supplier, "S1", "Alpha Distributors", null, false)));
        assertThatThrownBy(() -> asUser(() -> service.issue(draft.getId(), 0))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_SUPPLIER_INACTIVE"));
        assertThat(draft.getStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
    }

    @Test
    void cancelNeedsAReasonOfLimitedLengthAndAnOrderThatIsNotAlreadyCancelled() {
        PurchaseOrder issued = saved(PurchaseOrderStatus.ISSUED, 2, 1);

        for (String bad : new String[] { null, "", "   ", "x".repeat(201) }) {
            assertThatThrownBy(() -> asUser(() -> service.cancel(issued.getId(), new PurchaseOrderCancelRequest(bad), 2)))
                    .isInstanceOfSatisfying(MarunthagamException.class,
                            e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_REASON_INVALID"));
        }
        assertThat(issued.getStatus()).isEqualTo(PurchaseOrderStatus.ISSUED);

        var cancelled = asUser(() -> service.cancel(issued.getId(),
                new PurchaseOrderCancelRequest("  Supplier out of stock "), 2));
        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        assertThat(issued.getCancelReason()).isEqualTo("Supplier out of stock");

        assertThatThrownBy(() -> asUser(() -> service.cancel(issued.getId(), new PurchaseOrderCancelRequest("again"), 2)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NOT_CANCELLABLE"));
    }

    @Test
    void unknownOrderIsNotFound() {
        UUID id = UUID.randomUUID();
        when(orders.findForUpdate(tenant, id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.issue(id, 0))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_ORDER_NOT_FOUND");
                    assertThat(e.status().value()).isEqualTo(404);
                });
    }

    @Test
    void listRejectsAShortSearchABadStatusAndABackwardsDateRange() {
        var none = new PurchaseOrderFilter(null, null, null, "a", null, null);
        assertThatThrownBy(() -> asUser(() -> service.list(none, 0, 25))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("PURCHASE_SEARCH_TOO_SHORT"));
        var badStatus = new PurchaseOrderFilter("SHIPPED", null, null, null, null, null);
        assertThatThrownBy(() -> asUser(() -> service.list(badStatus, 0, 25))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_STATUS_INVALID"));
        var range = new PurchaseOrderFilter(null, null, null, null, TODAY, TODAY.minusDays(1));
        assertThatThrownBy(() -> asUser(() -> service.list(range, 0, 25))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_DATE_RANGE_INVALID"));
    }
}
