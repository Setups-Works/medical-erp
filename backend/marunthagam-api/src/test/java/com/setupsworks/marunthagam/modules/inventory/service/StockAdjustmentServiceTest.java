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
import static org.mockito.Mockito.verifyNoInteractions;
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
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalHandler;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.AdjustmentStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.StockAdjustment;
import com.setupsworks.marunthagam.modules.inventory.domain.StockAdjustmentLine;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockAdjustmentLineRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockAdjustmentRequest;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockAdjustmentMapperImpl;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentLineRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.LockedBatch;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Service rules without a database: maker-checker, creator-only cancel, stale versions, status
 * checks, the negative-stock guard on approval and that a failing approval writes no movement.
 */
class StockAdjustmentServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final StockAdjustmentRepository adjustments = mock(StockAdjustmentRepository.class);
    private final StockAdjustmentLineRepository adjustmentLines = mock(StockAdjustmentLineRepository.class);
    private final StockAdjustmentQueries store = mock(StockAdjustmentQueries.class);
    private final StockLedger ledger = mock(StockLedger.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final AuditPeople people = mock(AuditPeople.class);
    private final StockAdjustmentService service = new StockAdjustmentService(adjustments, adjustmentLines, store, ledger,
            new InventoryLimitsProperties(List.of(30, 60, 90), 100, 366, 30), mock(NumberSeriesFacade.class), audit, people, CLOCK,
            mock(ApprovalGate.class), mock(DamagedStockLedger.class), new StockAdjustmentMapperImpl());

    private final UUID tenant = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final UUID maker = UUID.randomUUID();
    private final UUID checker = UUID.randomUUID();
    private final UUID batch = UUID.randomUUID();
    private final StockAdjustment pending = new StockAdjustment(tenant, branch, UUID.randomUUID(), "ADJ/26-27/000001", "CORRECTION",
            "A note", null, null, maker, CLOCK.instant());
    private final UUID id = pending.getId();

    private StockAdjustmentLine line(String change) {
        StockAdjustmentLine line = new StockAdjustmentLine(tenant, branch, id, 1, batch, UUID.randomUUID(), null, "Item", "B1",
                new BigDecimal(change), maker, CLOCK.instant());
        when(adjustmentLines.findByTenantIdAndAdjustmentIdOrderByLineNo(tenant, id)).thenReturn(List.of(line));
        return line;
    }

    private void locked(String status, LocalDate expiry, String qty) {
        when(ledger.lockAt(eq(tenant), eq(branch), any(), any(), any())).thenReturn(Map.of(batch,
                new LockedBatch(batch, branch, UUID.randomUUID(), "B1", expiry, BigDecimal.TEN, BigDecimal.ONE, status, new BigDecimal(qty))));
    }

    private void found() {
        when(adjustments.findForUpdate(tenant, id)).thenReturn(Optional.of(pending));
    }

    private <T> T as(UUID user, Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static void refused(ThrowingCallable call, HttpStatus status, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.status()).isEqualTo(status);
            assertThat(e.code()).isEqualTo(code);
        });
    }

    private void nothingMoved() {
        verify(ledger, never()).change(any(), any(), any(), any());
        assertThat(pending.isPending()).isTrue();
        verify(audit, never()).record(any());
    }

    @Test
    void badInputIsRefusedWithAllFieldErrorsBeforeAnyLookup() {
        assertValidation(" a ", List.of(new StockAdjustmentLineRequest(batch, "-1")), "note", "SIZE");
        assertValidation("A note", List.of(), "lines", "NOT_EMPTY");
        assertValidation("A note", List.of(new StockAdjustmentLineRequest(batch, "0")), "lines[0].qtyChange", "NON_ZERO");
        assertValidation("A note", List.of(new StockAdjustmentLineRequest(batch, "1.23456")), "lines[0].qtyChange", "PATTERN");
        verify(store, never()).batchInfo(any(), anyCollection());
    }

    private void assertValidation(String note, List<StockAdjustmentLineRequest> lines, String field, String code) {
        assertThatThrownBy(() -> as(maker, () -> service.create(new StockAdjustmentRequest("DAMAGE", note, lines), null)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.code()).isEqualTo("COMMON_VALIDATION_FAILED");
                    assertThat(e.properties().get("errors").toString()).contains(field).contains(code);
                });
    }

    @Test
    void theCreatorCannotApproveOrRejectTheirOwnAdjustment() {
        found();
        refused(() -> as(maker, () -> service.approve(id, 0, null)), HttpStatus.FORBIDDEN, "INVENTORY_ADJUSTMENT_SELF_APPROVAL");
        refused(() -> as(maker, () -> service.reject(id, 0, "Not needed")), HttpStatus.FORBIDDEN, "INVENTORY_ADJUSTMENT_SELF_APPROVAL");
        nothingMoved();
    }

    @Test
    void staleVersionAndDecidedStatusAreConflicts() {
        found();
        refused(() -> as(checker, () -> service.approve(id, 2, null)), HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT");
        nothingMoved();
        pending.decide(AdjustmentStatus.APPROVED, null, checker, CLOCK.instant());
        refused(() -> as(checker, () -> service.approve(id, 0, null)), HttpStatus.CONFLICT, "INVENTORY_ADJUSTMENT_NOT_PENDING");
        refused(() -> as(maker, () -> service.cancel(id, 0)), HttpStatus.CONFLICT, "INVENTORY_ADJUSTMENT_NOT_PENDING");
    }

    @Test
    void onlyTheCreatorCancels() {
        found();
        refused(() -> as(checker, () -> service.cancel(id, 0)), HttpStatus.FORBIDDEN, "INVENTORY_ADJUSTMENT_CREATOR_ONLY");
        nothingMoved();
    }

    @Test
    void anApprovalThatWouldTakeStockBelowZeroWritesNoMovement() {
        found();
        line("-5");
        locked("ACTIVE", LocalDate.of(2027, 5, 31), "4.9999");
        assertThatThrownBy(() -> as(checker, () -> service.approve(id, 0, null))).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(e.code()).isEqualTo("INVENTORY_NEGATIVE_NOT_ALLOWED");
            assertThat(e.properties()).containsEntry("batchNo", "B1");
        });
        nothingMoved();
    }

    @Test
    void anApprovalPostsOneMovementPerLineAndKeepsTheBalancesOnTheLineBeforeDeciding() {
        found();
        StockAdjustmentLine line = line("-3.5");
        locked("BLOCKED", LocalDate.of(2020, 1, 31), "10");
        when(ledger.change(any(), any(), any(), any())).thenReturn(true);
        when(people.names(tenant)).thenReturn(Map.of());
        when(store.find(tenant, id)).thenReturn(Optional.of(new Header(id, branch, "Main", UUID.randomUUID(), "ADJ/26-27/000001", "APPROVED",
                "CORRECTION", "Count correction", "A note", maker, CLOCK.instant(), checker, CLOCK.instant(), "Checked", null, 1,
                CLOCK.instant(), 1)));

        as(checker, () -> service.approve(id, 0, " Checked "));

        // A decrease is fine even for a blocked, expired batch: that is how stock is written off.
        verify(ledger).change(new Posting(tenant, branch, "ADJUSTMENT", "STOCK_ADJUSTMENT", id, checker, CLOCK.instant()), batch,
                new BigDecimal("-3.5"), line.getId());
        assertThat(line.getQtyBefore()).isEqualByComparingTo("10");
        assertThat(line.getQtyAfter()).isEqualByComparingTo("6.5");
        verify(adjustmentLines).saveAllAndFlush(List.of(line));
        assertThat(pending.isPending()).isFalse();
        verify(audit).record(any());
    }

    @Test
    void anIncreaseToABlockedBatchIsRefusedAtApprovalToo() {
        found();
        line("2");
        locked("BLOCKED", LocalDate.of(2027, 5, 31), "1");
        refused(() -> as(checker, () -> service.approve(id, 0, null)), HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED");
        nothingMoved();
    }

    /** The approval inbox reaches the service without the adjustment page's controller, so it asks for the permission itself. */
    @Test
    void decidingFromTheApprovalInboxNeedsTheAdjustmentPermission() {
        PermissionChecker permissions = mock(PermissionChecker.class);
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions).require(anyString());
        StockAdjustmentService untouched = mock(StockAdjustmentService.class);
        StockAdjustmentApprovals inbox = new StockAdjustmentApprovals(untouched, store, permissions);
        ApprovalHandler.Request request = mock(ApprovalHandler.Request.class);
        refused(() -> inbox.approved(request), HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED");
        refused(() -> inbox.rejected(request), HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED");
        refused(() -> inbox.cancelled(request), HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED");
        verifyNoInteractions(untouched);
    }
}
