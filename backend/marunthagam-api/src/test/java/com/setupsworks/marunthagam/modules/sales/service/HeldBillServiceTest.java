package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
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
import com.setupsworks.marunthagam.modules.sales.repository.HeldBillStore;
import com.setupsworks.marunthagam.modules.sales.repository.HeldBillStore.Header;
import com.setupsworks.marunthagam.modules.sales.service.HeldBillService.Filters;
import com.setupsworks.marunthagam.modules.sales.service.HeldBillService.NewHeldBill;
import com.setupsworks.marunthagam.modules.sales.service.HeldBillService.NewLine;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The service's rules with every collaborator faked: order of checks, limits, idempotency, discard, audit. */
class HeldBillServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final UUID itemA = UUID.randomUUID();
    private final UUID itemB = UUID.randomUUID();
    private final UUID party = UUID.randomUUID();

    private final HeldBillStore store = mock(HeldBillStore.class);
    private final CatalogFacade catalog = mock(CatalogFacade.class);
    private final BatchLookup batches = mock(BatchLookup.class);
    private final CustomerLookup customers = mock(CustomerLookup.class);
    private final BranchDirectory branches = mock(BranchDirectory.class);
    private final BranchAccess access = mock(BranchAccess.class);
    private final AuditPeople people = mock(AuditPeople.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);

    private HeldBillService service;

    @BeforeEach
    void setUp() {
        service = new HeldBillService(mock(com.setupsworks.marunthagam.modules.inventory.api.StockReservations.class), store, catalog, batches, customers, branches, access, people, permissions, audit,
                new HeldBillProperties(2, 3), clock);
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

    private static NewLine line(UUID item, String qty) {
        return new NewLine(item, null, qty, null, null, null, null);
    }

    private NewHeldBill bill(NewLine... lines) {
        return new NewHeldBill(null, "  Counter 2 ", null, null, " note ", List.of(lines));
    }

    private Header header(UUID id, String status, long version) {
        return new Header(id, branch, "Main", user, "Counter 2", null, null, "note", status,
                Instant.parse("2026-12-08T10:00:00Z"), null, null, null, version, 1, new BigDecimal("2.0000"));
    }

    private void stubSaved(UUID id, Header saved) {
        when(store.insert(any(), any())).thenReturn(id);
        when(store.find(eq(tenant), eq(id), anyBoolean())).thenReturn(Optional.of(saved));
        when(store.lines(eq(tenant), eq(id))).thenReturn(List.of());
    }

    @Test
    void holdsABillWithTheServersNamesTidiedTextAndAnAuditEntry() {
        UUID id = UUID.randomUUID();
        stubSaved(id, header(id, "HELD", 0));

        var created = asUser(() -> service.hold(bill(line(itemA, "2")), null));

        assertThat(created.replayed()).isFalse();
        ArgumentCaptor<HeldBillStore.NewBill> head = ArgumentCaptor.forClass(HeldBillStore.NewBill.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<HeldBillStore.NewLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(store).insert(head.capture(), lines.capture());
        assertThat(head.getValue().branchId()).isEqualTo(branch); // the person's only branch
        assertThat(head.getValue().heldBy()).isEqualTo(user);
        assertThat(head.getValue().label()).isEqualTo("Counter 2");
        assertThat(head.getValue().notes()).isEqualTo("note");
        assertThat(lines.getValue()).singleElement().satisfies(l -> {
            assertThat(l.itemName()).isEqualTo("Amoxicillin"); // the server's snapshot
            assertThat(l.qty()).isEqualTo(new BigDecimal("2.0000"));
            assertThat(l.freeQty()).isEqualTo(new BigDecimal("0.0000"));
            assertThat(l.mrp()).isNull(); // nothing is worked out here
        });
        verify(store).lockBranchForHold(tenant, branch);
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().entityType()).isEqualTo(AuditEntity.HELD_BILL);
        assertThat(event.getValue().action()).isEqualTo(AuditAction.CREATE);
    }

    @Test
    void aCustomerGivesItsOwnNameAsTheSnapshotAndMustBeActive() {
        UUID id = UUID.randomUUID();
        stubSaved(id, header(id, "HELD", 0));
        asUser(() -> service.hold(new NewHeldBill(null, null, party, "typed name", null, List.of(line(itemA, "1"))),
                null));
        ArgumentCaptor<HeldBillStore.NewBill> head = ArgumentCaptor.forClass(HeldBillStore.NewBill.class);
        verify(store).insert(head.capture(), any());
        assertThat(head.getValue().customerName()).isEqualTo("Asha Devi");
        assertThat(head.getValue().partyId()).isEqualTo(party);

        when(customers.find(tenant, party)).thenReturn(Optional.of(new CustomerRef(party, "Asha Devi", false)));
        assertThatThrownBy(() -> asUser(() -> service.hold(
                new NewHeldBill(null, null, party, null, null, List.of(line(itemA, "1"))), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_PARTY_INACTIVE"));
        when(customers.find(tenant, party)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.hold(
                new NewHeldBill(null, null, party, null, null, List.of(line(itemA, "1"))), null)))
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
        assertThatThrownBy(() -> asUser(() -> service.hold(new NewHeldBill(null, "x".repeat(61), null, null, null,
                List.of(line(itemA, "1"))), null))).isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("SALES_HELD_LABEL_INVALID"));
        verifyNoInteractions(catalog, store);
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
        verify(store, never()).insert(any(), any());
    }

    @Test
    void aBatchMustBelongToTheMedicineAndTheBranch() {
        UUID batch = UUID.randomUUID();
        UUID otherBranch = UUID.randomUUID();
        when(batches.find(eq(tenant), any())).thenReturn(List.of(new BatchRef(batch, branch, itemB, "B1", null,
                BigDecimal.ZERO)));
        NewLine withBatch = new NewLine(itemA, batch, "1", null, null, null, null);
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
        when(store.countOpen(tenant, branch)).thenReturn(3L);
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemA, "1")), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_LIMIT_REACHED");
                    assertThat(e.status().value()).isEqualTo(409);
                });
        verify(store, never()).insert(any(), any());
    }

    @Test
    void branchRulesNotFoundNotYoursRequiredAndNone() {
        UUID elsewhere = UUID.randomUUID();
        assertThatThrownBy(() -> asUser(() -> service.hold(new NewHeldBill(elsewhere, null, null, null, null,
                List.of(line(itemA, "1"))), null))).isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("SALES_HELD_BRANCH_NOT_FOUND"));
        UUID second = UUID.randomUUID();
        when(branches.branches(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main", "MAIN", true),
                new BranchSummary(second, "Second", "SEC", false)));
        assertThatThrownBy(() -> asUser(() -> service.hold(new NewHeldBill(second, null, null, null, null,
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
        UUID id = UUID.randomUUID();
        when(store.findByIdempotencyKey(tenant, user, key)).thenReturn(Optional.of(header(id, "HELD", 0)));
        when(store.lines(eq(tenant), eq(id))).thenReturn(List.of());

        var again = asUser(() -> service.hold(bill(line(itemA, "1")), key));

        assertThat(again.replayed()).isTrue();
        assertThat(again.bill().id()).isEqualTo(id);
        verify(store, never()).insert(any(), any());
        verify(audit, never()).record(any());
        assertThatThrownBy(() -> asUser(() -> service.hold(new NewHeldBill(UUID.randomUUID(), null, null, null, null,
                List.of(line(itemA, "1"))), key))).isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("COMMON_IDEMPOTENCY_MISMATCH"));
    }

    @Test
    void discardingSetsDiscardedAuditsAndNeedsTheCurrentVersion() {
        UUID id = UUID.randomUUID();
        when(store.find(eq(tenant), eq(id), anyBoolean())).thenReturn(Optional.of(header(id, "HELD", 0)),
                Optional.of(header(id, "HELD", 0)), Optional.of(new Header(id, branch, "Main", user, "Counter 2", null,
                        null, "note", "DISCARDED", Instant.EPOCH, Instant.EPOCH, user, null, 1, 1, BigDecimal.ONE)));
        when(store.lines(eq(tenant), eq(id))).thenReturn(List.of());

        assertThatThrownBy(() -> asUser(() -> service.discard(id, "\"5\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        verify(store, never()).markDiscarded(any(), any(), any(), any());

        var after = asUser(() -> service.discard(id, "\"0\""));

        assertThat(after.status()).isEqualTo("DISCARDED");
        verify(store).markDiscarded(eq(tenant), eq(id), eq(user), any());
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().action()).isEqualTo(AuditAction.DISCARD);
    }

    @Test
    void aBillThatIsNotHeldCannotBeDiscardedAndMissingIfMatchIs428() {
        UUID id = UUID.randomUUID();
        when(store.find(eq(tenant), eq(id), anyBoolean())).thenReturn(Optional.of(header(id, "DISCARDED", 1)));
        assertThatThrownBy(() -> asUser(() -> service.discard(id, "\"0\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_NOT_HELD");
                    assertThat(e.status().value()).isEqualTo(409);
                });
        when(store.find(eq(tenant), eq(id), anyBoolean())).thenReturn(Optional.of(header(id, "HELD", 0)));
        assertThatThrownBy(() -> asUser(() -> service.discard(id, null))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.status().value()).isEqualTo(428));
        when(store.find(eq(tenant), eq(id), anyBoolean())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> asUser(() -> service.discard(id, "\"0\""))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_NOT_FOUND"));
    }

    @Test
    void listDefaultsToHeldRejectsShortSearchAndBadStatus() {
        when(store.count(eq(tenant), any())).thenReturn(0L);
        when(store.counts(eq(tenant), any(), any())).thenReturn(new HeldBillStore.Counts(2, 1));
        var page = asUser(() -> service.list(new Filters(null, null, null, false), 0, 25));
        ArgumentCaptor<HeldBillStore.Filter> filter = ArgumentCaptor.forClass(HeldBillStore.Filter.class);
        verify(store).count(eq(tenant), filter.capture());
        assertThat(filter.getValue().status()).isEqualTo("HELD");
        assertThat(page.summary().openCount()).isEqualTo(2);
        assertThat(page.summary().discardedCount()).isEqualTo(1);
        assertThat(page.limits().maxLines()).isEqualTo(2);
        assertThat(page.limits().maxOpenPerBranch()).isEqualTo(3);
        assertThat(page.actions()).singleElement().satisfies(a -> {
            assertThat(a.key()).isEqualTo("RESUME");
            assertThat(a.available()).isTrue();
            assertThat(a.reason()).isNull();
        });

        asUser(() -> service.list(new Filters("all", null, null, true), 0, 25));
        ArgumentCaptor<HeldBillStore.Filter> all = ArgumentCaptor.forClass(HeldBillStore.Filter.class);
        verify(store, org.mockito.Mockito.times(2)).count(eq(tenant), all.capture());
        assertThat(all.getValue().status()).isNull();
        assertThat(all.getValue().heldBy()).isEqualTo(user);

        assertThatThrownBy(() -> asUser(() -> service.list(new Filters(null, null, "a", false), 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_SEARCH_TOO_SHORT"));
        assertThatThrownBy(() -> asUser(() -> service.list(new Filters("RESUMED", null, null, false), 0, 25)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_HELD_STATUS_INVALID"));
    }

    @Test
    void everyEndpointChecksItsPermissionFirst() {
        doThrow(new MarunthagamException(org.springframework.http.HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require(any());
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> asUser(() -> service.list(new Filters(null, null, null, false), 0, 25)))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.get(id))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.hold(bill(line(itemA, "1")), null))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> asUser(() -> service.discard(id, "\"0\""))).isInstanceOf(MarunthagamException.class);
        verify(permissions, atLeastOnce()).require(HeldBillService.VIEW);
        verify(permissions, atLeastOnce()).require(HeldBillService.MANAGE);
        verifyNoInteractions(store);
    }
}
