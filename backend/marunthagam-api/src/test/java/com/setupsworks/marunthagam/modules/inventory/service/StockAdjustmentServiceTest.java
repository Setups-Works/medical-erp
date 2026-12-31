package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentStore.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentStore.Line;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentStore.LockedBatch;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService.NewAdjustment;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService.NewAdjustmentLine;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Service rules without a database: permission first, maker-checker, creator-only cancel, stale versions, status
 * checks, the negative-stock guard on approval and that a failing approval writes no movement.
 */
class StockAdjustmentServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final StockAdjustmentStore store = mock(StockAdjustmentStore.class);
    private final NumberSeriesFacade numbers = mock(NumberSeriesFacade.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final AuditPeople people = mock(AuditPeople.class);
    private final StockAdjustmentService service = new StockAdjustmentService(store,
            new InventoryLimitsProperties(List.of(30, 60, 90), 100, 366, 30), numbers, permissions, audit, people, CLOCK, mock(com.setupsworks.marunthagam.modules.approval.api.ApprovalGate.class), org.mockito.Mockito.mock(DamagedStockLedger.class));

    private final UUID tenant = UUID.randomUUID();
    private final UUID maker = UUID.randomUUID();
    private final UUID checker = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final UUID batch = UUID.randomUUID();

    private Header header(String status, long version) {
        return new Header(id, UUID.randomUUID(), "Main", UUID.randomUUID(), "ADJ/26-27/000001", status, "CORRECTION",
                "Count correction", "A note", maker, Instant.now(), null, null, null, null, 1, Instant.now(), version);
    }

    private Line line(String change) {
        return new Line(UUID.randomUUID(), 1, batch, UUID.randomUUID(), null, "Item", "B1", LocalDate.of(2027, 5, 31),
                BigDecimal.TEN, new BigDecimal(change), null, null);
    }

    private <T> T as(UUID user, java.util.function.Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    @Test
    void everyActionChecksItsPermissionBeforeReadingAnything() {
        for (String permission : new String[] { StockAdjustmentService.CREATE, StockAdjustmentService.APPROVE,
                StockAdjustmentService.VIEW }) {
            doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                    .require(permission);
        }
        NewAdjustment cmd = new NewAdjustment("DAMAGE", "A note", List.of(new NewAdjustmentLine(batch, "-1")));
        assertThatThrownBy(() -> as(maker, () -> service.create(cmd, null))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> as(maker, () -> service.approve(id, 0, null))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> as(maker, () -> service.reject(id, 0, "No good"))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> as(maker, () -> service.cancel(id, 0))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> as(maker, () -> service.get(id))).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> as(maker, () -> service.list(null, null, null, null, null, 0, 25)))
                .isInstanceOf(MarunthagamException.class);
        verify(store, never()).find(any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(store, never()).insertHeader(any(), any(), any(), anyString(), anyString(), anyString(), any(), any(),
                any(), any());
    }

    @Test
    void reasonsNeedEitherTheViewOrTheCreatePermission() {
        when(permissions.has(StockAdjustmentService.VIEW)).thenReturn(false);
        when(permissions.has(StockAdjustmentService.CREATE)).thenReturn(true);
        assertThat(as(maker, service::reasons).items()).isEmpty();
        when(permissions.has(StockAdjustmentService.CREATE)).thenReturn(false);
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(StockAdjustmentService.VIEW);
        assertThatThrownBy(() -> as(maker, service::reasons)).isInstanceOf(MarunthagamException.class);
    }

    @Test
    void badInputIsRefusedWithAllFieldErrorsBeforeAnyLookup() {
        assertValidation(new NewAdjustment("DAMAGE", " a ", List.of(new NewAdjustmentLine(batch, "-1"))), "note", "SIZE");
        assertValidation(new NewAdjustment("DAMAGE", "A note", List.of()), "lines", "NOT_EMPTY");
        assertValidation(new NewAdjustment("DAMAGE", "A note", List.of(new NewAdjustmentLine(batch, "0"))),
                "lines[0].qtyChange", "NON_ZERO");
        assertValidation(new NewAdjustment("DAMAGE", "A note", List.of(new NewAdjustmentLine(batch, "1.23456"))),
                "lines[0].qtyChange", "PATTERN");
        verify(store, never()).batchInfo(any(), anyCollection());
    }

    private void assertValidation(NewAdjustment cmd, String field, String code) {
        assertThatThrownBy(() -> as(maker, () -> service.create(cmd, null))).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(e.code()).isEqualTo("COMMON_VALIDATION_FAILED");
            assertThat(e.properties().get("errors").toString()).contains(field).contains(code);
        });
    }

    @Test
    void theCreatorCannotApproveOrRejectTheirOwnAdjustment() {
        when(store.find(tenant, id, true)).thenReturn(Optional.of(header("PENDING_APPROVAL", 0)));
        assertThatThrownBy(() -> as(maker, () -> service.approve(id, 0, null))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.code()).isEqualTo("INVENTORY_ADJUSTMENT_SELF_APPROVAL");
                });
        assertThatThrownBy(() -> as(maker, () -> service.reject(id, 0, "Not needed"))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("INVENTORY_ADJUSTMENT_SELF_APPROVAL"));
        verify(store, never()).insertMovement(any(), any(), any(), any(), anyString(), anyString(), any(), any(), any(), any());
        verify(store, never()).decide(any(), any(), anyString(), any(), any(), any());
    }

    @Test
    void staleVersionAndDecidedStatusAreConflicts() {
        when(store.find(tenant, id, true)).thenReturn(Optional.of(header("PENDING_APPROVAL", 3)));
        assertThatThrownBy(() -> as(checker, () -> service.approve(id, 2, null))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("COMMON_VERSION_CONFLICT"));
        when(store.find(tenant, id, true)).thenReturn(Optional.of(header("APPROVED", 4)));
        assertThatThrownBy(() -> as(checker, () -> service.approve(id, 4, null))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.code()).isEqualTo("INVENTORY_ADJUSTMENT_NOT_PENDING");
                });
        assertThatThrownBy(() -> as(maker, () -> service.cancel(id, 4))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("INVENTORY_ADJUSTMENT_NOT_PENDING"));
        verify(store, never()).decide(any(), any(), anyString(), any(), any(), any());
    }

    @Test
    void onlyTheCreatorCancels() {
        when(store.find(tenant, id, true)).thenReturn(Optional.of(header("PENDING_APPROVAL", 0)));
        assertThatThrownBy(() -> as(checker, () -> service.cancel(id, 0))).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(e.code()).isEqualTo("INVENTORY_ADJUSTMENT_CREATOR_ONLY");
        });
        verify(store, never()).decide(any(), any(), anyString(), any(), any(), any());
    }

    @Test
    void anApprovalThatWouldTakeStockBelowZeroWritesNoMovement() {
        when(store.find(tenant, id, true)).thenReturn(Optional.of(header("PENDING_APPROVAL", 0)));
        when(store.lines(tenant, id)).thenReturn(List.of(line("-5")));
        when(store.lockBalance(tenant, batch))
                .thenReturn(new LockedBatch(batch, "B1", "ACTIVE", LocalDate.of(2027, 5, 31), new BigDecimal("4.9999")));
        assertThatThrownBy(() -> as(checker, () -> service.approve(id, 0, null))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.code()).isEqualTo("INVENTORY_NEGATIVE_NOT_ALLOWED");
                    assertThat(e.properties()).containsEntry("batchNo", "B1");
                });
        verify(store, never()).insertMovement(any(), any(), any(), any(), anyString(), anyString(), any(), any(), any(), any());
        verify(store, never()).setBalance(any(), any(), any(), any(), any());
        verify(store, never()).decide(any(), any(), anyString(), any(), any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void anApprovalInsertsOneMovementPerLineAndMovesTheBalanceBeforeDeciding() {
        Line l = line("-3.5");
        when(store.find(tenant, id, true)).thenReturn(Optional.of(header("PENDING_APPROVAL", 0)));
        when(store.find(tenant, id, false)).thenReturn(Optional.of(header("APPROVED", 1)));
        when(store.lines(any(), any())).thenReturn(List.of(l));
        when(store.lockBalance(tenant, batch))
                .thenReturn(new LockedBatch(batch, "B1", "BLOCKED", LocalDate.of(2020, 1, 31), new BigDecimal("10")));
        when(people.names(tenant)).thenReturn(Map.of());
        as(checker, () -> service.approve(id, 0, " Checked "));
        // A decrease is fine even for a blocked, expired batch: that is how stock is written off.
        verify(store).insertMovement(eq(tenant), any(), eq(batch), eq(new BigDecimal("-3.5")), eq("ADJUSTMENT"),
                eq("STOCK_ADJUSTMENT"), eq(id), eq(l.id()), eq(checker), any());
        verify(store).setBalance(eq(tenant), eq(batch), eq(new BigDecimal("6.5000")), eq(checker), any());
        verify(store).applyLine(eq(tenant), eq(l.id()), eq(new BigDecimal("10")), eq(new BigDecimal("6.5000")), eq(checker),
                any());
        verify(store).decide(eq(tenant), eq(id), eq("APPROVED"), eq(checker), eq("Checked"), any());
        verify(audit).record(any());
    }

    @Test
    void anIncreaseToABlockedBatchIsRefusedAtApprovalToo() {
        when(store.find(tenant, id, true)).thenReturn(Optional.of(header("PENDING_APPROVAL", 0)));
        when(store.lines(tenant, id)).thenReturn(List.of(line("2")));
        when(store.lockBalance(tenant, batch))
                .thenReturn(new LockedBatch(batch, "B1", "BLOCKED", LocalDate.of(2027, 5, 31), BigDecimal.ONE));
        assertThatThrownBy(() -> as(checker, () -> service.approve(id, 0, null))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(e.code()).isEqualTo("INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED");
                });
        verify(store, never()).setBalance(any(), any(), any(), any(), any());
    }
}
