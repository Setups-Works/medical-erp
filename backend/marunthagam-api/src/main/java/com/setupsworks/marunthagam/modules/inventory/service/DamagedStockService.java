package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.AdjustmentRules;
import com.setupsworks.marunthagam.modules.inventory.domain.DamagedStockView;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailStore;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockStore.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Damage management (/inventory/damaged, MKT-04): goods that can't be sold but are still in the shop, per batch, with what breakage
 * claims already ask for. They come in from an approved adjustment with the damage reason and from customer returns marked not saleable, and
 * leave by a purchase return, a destruction record, or here: put back on the shelf or thrown away, with a reason. Reading needs
 * {@code inventory.adjustment.view}, moving {@code inventory.adjustment.approve} (it changes stock at once). Builder's rules, Prakalya
 * to confirm: a claim counts while it is open, submitted or settled, matched by medicine, batch number, expiry date and branch.
 */
@Service
public class DamagedStockService {

    public static final String VIEW = "inventory.adjustment.view";

    /** The stock adjustment reason and the supplier claim type that mean damage (platform lists, not tenant options). */
    static final String DAMAGE_REASON = "DAMAGE";
    static final String BREAKAGE_CLAIM = "BREAKAGE";

    private final DamagedStockStore store;
    private final StockStore stock;
    private final PermissionChecker permissions;
    private final DamagedStockLedger ledger;
    private final StockAdjustmentStore balances;
    private final BatchDetailStore batches;
    private final AuditRecorder audit;
    private final Clock clock;

    DamagedStockService(DamagedStockStore store, StockStore stock, PermissionChecker permissions, DamagedStockLedger ledger, StockAdjustmentStore balances,
            BatchDetailStore batches, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.permissions = permissions;
        this.ledger = ledger;
        this.balances = balances;
        this.batches = batches;
        this.audit = audit;
        this.clock = clock;
    }

    /** Quantities and money are decimal text with 4 decimals; unitCost and value are null when no cost is known. */
    public record DamagedLine(UUID batchId, UUID itemId, UUID branchId, String itemCode, String itemName, String branchName, String batchNo,
            LocalDate expiryDate, String damagedQty, String claimedQty, String unclaimedQty, String unitCost,
            String value, Instant lastDamagedAt) {
    }

    public record DamagedTotals(String damagedQty, String unclaimedQty, String value) {
    }

    /** totalItems and totals cover the whole filtered list, not just this page. */
    public record DamagedPage(List<DamagedLine> items, int page, int size, long totalItems, int totalPages,
            DamagedTotals totals, @Schema(description = "These goods can be returned to the supplier, put back or thrown away") boolean movable) {
    }

    @Transactional(readOnly = true)
    public DamagedPage list(String q, UUID branchId, DamagedStockView view, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        DamagedStockStore.Totals totals = store.totals(tenantId, BREAKAGE_CLAIM, branchId, search, view);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<DamagedLine> rows = offset >= totals.batchCount() ? List.of()
                : store.page(tenantId, BREAKAGE_CLAIM, branchId, search, view, (int) offset, size)
                        .stream().map(DamagedStockService::line).toList();
        return new DamagedPage(rows, page, size, totals.batchCount(), StockService.pages(totals.batchCount(), size),
                new DamagedTotals(StockRules.text(totals.damagedQty()), StockRules.text(totals.unclaimedQty()),
                        StockRules.text(totals.value())), true);
    }

    /**
     * Puts damaged goods back on the shelf (an active batch that has not expired) or records that they were thrown away. The same key again
     * changes nothing. Answers what is left in damaged stock.
     */
    @Transactional
    public String move(UUID batchId, boolean putBack, BigDecimal qty, String note, UUID key) {
        permissions.require(StockAdjustmentService.APPROVE);
        UUID tenantId = TenantContext.requireTenantId();
        BatchDetailStore.Batch b = batches.find(tenantId, batchId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BATCH_NOT_FOUND",
                "This batch doesn't exist."));
        batches.lock(tenantId, batchId); // a repeated key waits here for the first request
        String why = note.trim().replaceAll("\\s+", " ");
        if (why.length() < 3) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_DAMAGED_NOTE_INVALID", "Give a reason of 3 to 200 characters.").setProperty("field", "note");
        }
        if (key == null || !store.keyUsed(tenantId, key)) {
            UUID userId = TenantContext.userId().orElse(null);
            Instant now = clock.instant();
            UUID movement = ledger.move(tenantId, b.branchId(), batchId, qty.negate(), putBack ? "PUT_BACK" : "THROWN_AWAY", null, null, why, key, userId);
            if (putBack) {
                if (!AdjustmentRules.increaseAllowed(b.status(), b.expiryDate(), StockRules.today(clock))) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_DAMAGED_PUT_BACK_REFUSED",
                            "Only an active batch that has not expired can go back on the shelf.").setProperty("field", "action");
                }
                balances.ensureBalances(tenantId, List.of(batchId), userId, now);
                BigDecimal after = balances.lockBalance(tenantId, batchId).qty().add(qty);
                balances.insertMovement(tenantId, b.branchId(), batchId, qty, StockAdjustmentService.MOVEMENT_TYPE, "DAMAGED_STOCK", movement, null, userId, now);
                balances.setBalance(tenantId, batchId, after, userId, now);
            }
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, batchId, (putBack ? "Put back on the shelf " : "Threw away ") + qty.stripTrailingZeros().toPlainString()
                    + " of damaged batch " + b.batchNo() + " of " + b.itemName() + " at " + b.branchName() + ": " + why));
        }
        return StockRules.text(ledger.onHand(tenantId, List.of(batchId)).getOrDefault(batchId, BigDecimal.ZERO));
    }

    private static DamagedLine line(Row r) {
        BigDecimal value = StockRules.batchValue(r.damagedQty(), StockRules.unitCost(r.landedCost(), r.purchaseRate()));
        BigDecimal cost = StockRules.unitCost(r.landedCost(), r.purchaseRate());
        return new DamagedLine(r.batchId(), r.itemId(), r.branchId(), r.itemCode(), r.itemName(), r.branchName(),
                r.batchNo(), r.expiryDate(), StockRules.text(r.damagedQty()), StockRules.text(r.claimedQty()),
                StockRules.text(r.unclaimedQty()), cost == null ? null : StockRules.text(cost),
                value == null ? null : StockRules.text(value), r.lastDamagedAt());
    }
}
