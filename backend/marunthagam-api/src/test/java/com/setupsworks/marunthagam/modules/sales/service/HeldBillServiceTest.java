package com.setupsworks.marunthagam.modules.sales.service;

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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup.BatchRef;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBill;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillFilter;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillHoldRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillLineRequest;
import com.setupsworks.marunthagam.modules.sales.mapper.HeldBillMapper;
import com.setupsworks.marunthagam.modules.sales.repository.HeldBillRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;

/** The service's rules with every collaborator faked: order of checks, limits, idempotency, discard, audit. */
class HeldBillServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final UUID itemA = UUID.randomUUID();
    private final UUID itemB = UUID.randomUUID();
    private final UUID party = UUID.randomUUID();

    private final HeldBillRepository bills = mock(HeldBillRepository.class);
    private final SaleReferences references = mock(SaleReferences.class);
    private final SaleBranch main = mock(SaleBranch.class);
    private final CatalogFacade catalog = mock(CatalogFacade.class);
    private final BatchLookup batches = mock(BatchLookup.class);
    private final CustomerLookup customers = mock(CustomerLookup.class);
    private final BranchDirectory branches = mock(BranchDirectory.class);
    private final BranchAccess access = mock(BranchAccess.class);
    private final AuditPeople people = mock(AuditPeople.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);

    private HeldBillService service;

    @BeforeEach
    void setUp() {
        service = new HeldBillService(mock(com.setupsworks.marunthagam.modules.inventory.api.StockReservations.class), bills, Mappers.getMapper(HeldBillMapper.class), references, catalog, batches, customers, branches, access, people, audit,
                new HeldBillProperties(2, 3), clock);
        when(main.getId()).thenReturn(branch);
        when(main.getName()).thenReturn("Main");
        when(references.of(SaleBranch.class, branch)).thenReturn(main);
        when(catalog.findItem(itemA)).thenReturn(Optional.of(new ItemRef(itemA, "Amoxicillin", true, false)));
        when(catalog.findItem(itemB)).thenReturn(Optional.of(new ItemRef(itemB, "Cetirizine", true, false)));
        when(branches.branches(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main", "MAIN", true)));
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of(branch));
        when(customers.find(tenant, party)).thenReturn(Optional.of(new CustomerRef(party, "Asha Devi", true)));
        when(batches.find(eq(tenant), any())).thenReturn(List.of());
        when(people.names(tenant)).thenReturn(Map.of(user, "Counter Person"));
    }

    private <T> T asUser(java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static HeldBillLineRequest line(UUID item, String qty) {
        return new HeldBillLineRequest(item, null, qty, null, null, null, null);
    }

    private HeldBillHoldRequest bill(HeldBillLineRequest... lines) {
        return new HeldBillHoldRequest(null, "  Counter 2 ", null, null, " note ", List.of(lines));
    }

    private HeldBill saved() {
        return new HeldBill(tenant, main, new HeldBill.Note("Counter 2", null, null, "note"),
                List.of(new HeldBill.Line(itemA, "Amoxicillin", null, null, new BigDecimal("2.0000"), BigDecimal.ZERO, null, null, null)),
                null, user, clock.instant());
    }

    private HeldBill held() {
        ArgumentCaptor<HeldBill> bill = ArgumentCaptor.forClass(HeldBill.class);
        verify(bills).saveAndFlush(bill.capture());
        return bill.getValue();
    }

    @Test
    void holdsABillWithTheServersNamesTidiedTextAndAnAuditEntry() {
        var created = asUser(() -> service.hold(bill(line(itemA, "2")), null));

        assertThat(created.replayed()).isFalse();
        assertThat(created.bill().qtyTotal()).isEqualTo("2");
        assertThat(created.bill().lineCount()).isEqualTo(1);
        assertThat(created.bill().heldByName()).isEqualTo("Counter Person");
        HeldBill held = held();
        assertThat(held.getBranchId()).isEqualTo(branch); // the person's only branch
        assertThat(held.getHeldBy()).isEqualTo(user);
        assertThat(held.getLabel()).isEqualTo("Counter 2");
        assertThat(held.getNotes()).isEqualTo("note");
        assertThat(held.getLines()).singleElement().satisfies(l -> {
            assertThat(l.getItemName()).isEqualTo("Amoxicillin"); // the server's snapshot
            assertThat(l.getQty()).isEqualTo(new BigDecimal("2.0000"));
            assertThat(l.getFreeQty()).isEqualTo(new BigDecimal("0.0000"));
            assertThat(l.getMrp()).isNull(); // nothing is worked out here
        });
        verify(bills).lockKey("held-bill:" + tenant + ":" + branch);
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().entityType()).isEqualTo(AuditEntity.HELD_BILL);
        assertThat(event.getValue().action()).isEqualTo(AuditAction.CREATE);
    }

    @Test
    void aCustomerGivesItsOwnNameAsTheSnapshotAndMustBeActive() {
        asUser(() -> service.hold(new HeldBillHoldRequest(null, null, party, "typed name", null, List.of(line(itemA, "1"))),
                null));
        HeldBill held = held();
        assertThat(held.getCustomerName()).isEqualTo("Asha Devi");
        assertThat(held.getPartyId()).isEqualTo(party);

        when(customers.find(tenant, party)).thenReturn(Optional.of(new CustomerRef(party, "Asha Devi", false)));
        assertThatThrownBy(() -> asUser(() -> service.hold(
                new HeldBillHoldRequest(null, null, party, null, null, List.of(line(itemA, "1"))), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_PARTY_INACTIVE"));
        when(customers.find(tenant, party)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.hold(
                new HeldBillHoldRequest(null, null, party, null, null, List.of(line(itemA, "1"))), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.status().value()).isEqualTo(404));
    }

    @Test
    void checksThatNeedNoDatabaseRunBeforeAnyLookup() {
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemA, "1"), line(itemB, "1"), line(itemA, "1")),
                null))).isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_TOO_MANY_LINES");
                    assertThat(e.status().value()).isEqualTo(422);
                });
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemA, "0")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_QTY_INVALID");
                    assertThat(e.properties()).containsEntry("field", "lines[0].qty");
                });
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_LINES_REQUIRED"));
        assertThatThrownBy(() -> asUser(() -> service.hold(new HeldBillHoldRequest(null, "x".repeat(61), null, null, null,
                List.of(line(itemA, "1"))), null))).isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("SALES_HELD_LABEL_INVALID"));
        verifyNoInteractions(catalog, bills);
    }

    @Test
    void anInactiveOrUnknownMedicineIsRefusedWithItsLine() {
        UUID gone = UUID.randomUUID();
        when(catalog.findItem(gone)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemA, "1"), line(gone, "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_ITEM_NOT_FOUND");
                    assertThat(e.properties()).containsEntry("field", "lines[1].itemId");
                });
        when(catalog.findItem(itemB)).thenReturn(Optional.of(new ItemRef(itemB, "Cetirizine", false, false)));
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemB, "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_ITEM_INACTIVE"));
        verify(bills, never()).saveAndFlush(any());
    }

    @Test
    void aBatchMustBelongToTheMedicineAndTheBranch() {
        UUID batch = UUID.randomUUID();
        UUID otherBranch = UUID.randomUUID();
        when(batches.find(eq(tenant), any())).thenReturn(List.of(new BatchRef(batch, branch, itemB, "B1", null,
                BigDecimal.ZERO)));
        HeldBillLineRequest withBatch = new HeldBillLineRequest(itemA, batch, "1", null, null, null, null);
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(withBatch), null))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_BATCH_MISMATCH"));
        when(batches.find(eq(tenant), any())).thenReturn(List.of(new BatchRef(batch, otherBranch, itemA, "B1", null,
                BigDecimal.ZERO)));
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(withBatch), null))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_BATCH_MISMATCH"));
        when(batches.find(eq(tenant), any())).thenReturn(List.of());
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(withBatch), null))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_BATCH_NOT_FOUND"));
    }

    @Test
    void theOpenLimitIsPerBranchAndRefusesWith409() {
        when(bills.countByTenantIdAndBranch_IdAndStatus(tenant, branch, HeldBillStatus.HELD)).thenReturn(3L);
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemA, "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_LIMIT_REACHED");
                    assertThat(e.status().value()).isEqualTo(409);
                });
        verify(bills, never()).saveAndFlush(any());
    }

    @Test
    void branchRulesNotFoundNotYoursRequiredAndNone() {
        UUID elsewhere = UUID.randomUUID();
        assertThatThrownBy(() -> asUser(() -> service.hold(new HeldBillHoldRequest(elsewhere, null, null, null, null,
                List.of(line(itemA, "1"))), null))).isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("SALES_HELD_BRANCH_NOT_FOUND"));
        UUID second = UUID.randomUUID();
        when(branches.branches(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main", "MAIN", true),
                new BranchSummary(second, "Second", "SEC", false)));
        assertThatThrownBy(() -> asUser(() -> service.hold(new HeldBillHoldRequest(second, null, null, null, null,
                List.of(line(itemA, "1"))), null))).isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("SALES_HELD_BRANCH_INVALID"));
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of(branch, second));
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemA, "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_BRANCH_REQUIRED"));
        when(access.usable(eq(tenant), eq(user), any())).thenReturn(Set.of());
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemA, "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_NO_BRANCH"));
    }

    @Test
    void theSameKeyReturnsTheFirstBillAndAnotherBranchIsAMismatch() {
        UUID key = UUID.randomUUID();
        HeldBill first = saved();
        when(bills.findByTenantIdAndHeldByAndIdempotencyKey(tenant, user, key)).thenReturn(Optional.of(first));

        var again = asUser(() -> service.hold(bill(line(itemA, "1")), key));

        assertThat(again.replayed()).isTrue();
        assertThat(again.bill().id()).isEqualTo(first.getId());
        verify(bills, never()).saveAndFlush(any());
        verify(audit, never()).record(any());
        assertThatThrownBy(() -> asUser(() -> service.hold(new HeldBillHoldRequest(UUID.randomUUID(), null, null, null, null,
                List.of(line(itemA, "1"))), key))).isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("COMMON_IDEMPOTENCY_MISMATCH"));
    }

    @Test
    void discardingSetsDiscardedAuditsAndNeedsTheCurrentVersion() {
        HeldBill bill = saved();
        UUID id = bill.getId();
        when(bills.findForUpdate(tenant, id)).thenReturn(Optional.of(bill));

        assertThatThrownBy(() -> asUser(() -> service.discard(id, 5))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        assertThat(bill.getStatus()).isEqualTo(HeldBillStatus.HELD);

        var after = asUser(() -> service.discard(id, 0));
        assertThat(after.status()).isEqualTo("DISCARDED");
        assertThat(after.discardedById()).isEqualTo(user);
        assertThat(after.discardedAt()).isEqualTo(clock.instant());
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().action()).isEqualTo(AuditAction.DISCARD);
        assertThat(event.getValue().before()).isEqualTo(Map.of("status", "HELD"));
    }

    /** A missing If-Match is a 428 from the controller: HeldBillIntegrationTest. */
    @Test
    void aBillThatIsNotHeldCannotBeDiscarded() {
        HeldBill bill = saved();
        UUID id = bill.getId();
        bill.discard(user, clock.instant());
        when(bills.findForUpdate(tenant, id)).thenReturn(Optional.of(bill));
        assertThatThrownBy(() -> asUser(() -> service.discard(id, 0))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_NOT_HELD");
                    assertThat(e.status().value()).isEqualTo(409);
                });
        when(bills.findForUpdate(tenant, id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.discard(id, 0))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_NOT_FOUND"));
    }

    @Test
    void listDefaultsToHeldRejectsShortSearchAndBadStatus() {
        HeldBillRepository.Counts counts = mock(HeldBillRepository.Counts.class);
        when(counts.getOpen()).thenReturn(2L);
        when(counts.getDiscarded()).thenReturn(1L);
        when(bills.search(eq(tenant), any(), any())).thenReturn(Page.empty());
        when(bills.countStates(eq(tenant), any())).thenReturn(counts);
        var page = asUser(() -> service.list(new HeldBillFilter(null, null, null, false), 0, 25));
        ArgumentCaptor<HeldBillRepository.Filter> filter = ArgumentCaptor.forClass(HeldBillRepository.Filter.class);
        verify(bills).search(eq(tenant), filter.capture(), any());
        assertThat(filter.getValue().states()).containsExactly(HeldBillStatus.HELD);
        assertThat(page.summary().openCount()).isEqualTo(2);
        assertThat(page.summary().discardedCount()).isEqualTo(1);
        assertThat(page.limits().maxLines()).isEqualTo(2);
        assertThat(page.limits().maxOpenPerBranch()).isEqualTo(3);
        assertThat(page.actions()).singleElement().satisfies(a -> {
            assertThat(a.key()).isEqualTo("RESUME");
            assertThat(a.available()).isTrue();
            assertThat(a.reason()).isNull();
        });

        asUser(() -> service.list(new HeldBillFilter("all", null, null, true), 0, 25));
        ArgumentCaptor<HeldBillRepository.Filter> all = ArgumentCaptor.forClass(HeldBillRepository.Filter.class);
        verify(bills, org.mockito.Mockito.times(2)).search(eq(tenant), all.capture(), any());
        assertThat(all.getValue().states()).containsExactly(HeldBillStatus.values());
        assertThat(all.getValue().anyHolder()).isFalse();
        assertThat(all.getValue().heldBy()).isEqualTo(user);

        assertThatThrownBy(() -> asUser(() -> service.list(new HeldBillFilter(null, null, "a", false), 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_SEARCH_TOO_SHORT"));
        assertThatThrownBy(() -> asUser(() -> service.list(new HeldBillFilter("RESUMED", null, null, false), 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_STATUS_INVALID"));
    }
}
