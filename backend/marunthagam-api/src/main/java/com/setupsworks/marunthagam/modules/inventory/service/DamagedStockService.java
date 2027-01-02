package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.AdjustmentRules;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.DamagedMoveRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.DamagedStockView;
import com.setupsworks.marunthagam.modules.inventory.dto.response.DamagedLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.DamagedMoveResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.DamagedPageResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.DamagedStockMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockMovementRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockQueries.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockBatchRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.security.TenantContext;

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

    /** The stock adjustment reason and the supplier claim type that mean damage (platform lists, not tenant options). */
    static final String DAMAGE_REASON = "DAMAGE";
    static final String BREAKAGE_CLAIM = "BREAKAGE";

    private final DamagedStockQueries store;
    private final DamagedStockMovementRepository movements;
    private final DamagedStockLedger damaged;
    private final StockLedger shelf;
    private final StockBatchRepository stockBatches;
    private final BatchDetailQueries batches;
    private final StockQueries stock;
    private final AuditRecorder audit;
    private final Clock clock;
    private final DamagedStockMapper mapper;

    DamagedStockService(DamagedStockQueries store, DamagedStockMovementRepository movements, DamagedStockLedger damaged, StockLedger shelf,
            StockBatchRepository stockBatches, BatchDetailQueries batches, StockQueries stock, AuditRecorder audit, Clock clock,
            DamagedStockMapper mapper) {
        this.store = store;
        this.movements = movements;
        this.damaged = damaged;
        this.shelf = shelf;
        this.stockBatches = stockBatches;
        this.batches = batches;
        this.stock = stock;
        this.audit = audit;
        this.clock = clock;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public DamagedPageResponse list(String q, UUID branchId, DamagedStockView view, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        DamagedStockQueries.Totals totals = store.totals(tenantId, BREAKAGE_CLAIM, branchId, search, view);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<DamagedLineResponse> rows = offset >= totals.batchCount() ? List.of()
                : store.page(tenantId, BREAKAGE_CLAIM, branchId, search, view, (int) offset, size)
                        .stream().map(this::line).toList();
        return new DamagedPageResponse(rows, page, size, totals.batchCount(), StockService.pages(totals.batchCount(), size),
                mapper.toTotals(totals), true);
    }

    /**
     * Puts damaged goods back on the shelf (an active batch that has not expired) or records that they were thrown away. The same key again
     * changes nothing. Answers what is left in damaged stock.
     */
    @Transactional
    public DamagedMoveResponse move(UUID batchId, DamagedMoveRequest request, UUID key) {
        UUID tenantId = TenantContext.requireTenantId();
        boolean putBack = "PUT_BACK".equals(request.action());
        BigDecimal qty = new BigDecimal(request.qty());
        stockBatches.findForUpdate(tenantId, batchId).orElseThrow(DamagedStockService::noBatch); // a repeated key waits here for the first request
        BatchDetailQueries.Batch b = batches.find(tenantId, batchId).orElseThrow(DamagedStockService::noBatch);
        String why = request.note().trim().replaceAll("\\s+", " ");
        if (why.length() < 3) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_DAMAGED_NOTE_INVALID", "Give a reason of 3 to 200 characters.").setProperty("field", "note");
        }
        if (key == null || !movements.existsByTenantIdAndIdempotencyKey(tenantId, key)) {
            UUID userId = TenantContext.userId().orElse(null);
            UUID movement = damaged.move(tenantId, b.branchId(), batchId, qty.negate(), putBack ? "PUT_BACK" : "THROWN_AWAY", null, null, why, key, userId);
            if (putBack) {
                if (!AdjustmentRules.increaseAllowed(b.status(), b.expiryDate(), StockRules.today(clock))) {
                    throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_DAMAGED_PUT_BACK_REFUSED",
                            "Only an active batch that has not expired can go back on the shelf.").setProperty("field", "action");
                }
                shelf.add(new Posting(tenantId, b.branchId(), StockAdjustmentService.MOVEMENT_TYPE, "DAMAGED_STOCK", movement, userId, clock.instant()),
                        batchId, qty, null);
            }
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, batchId, (putBack ? "Put back on the shelf " : "Threw away ") + qty.stripTrailingZeros().toPlainString()
                    + " of damaged batch " + b.batchNo() + " of " + b.itemName() + " at " + b.branchName() + ": " + why));
        }
        return new DamagedMoveResponse(StockRules.text(damaged.onHand(tenantId, List.of(batchId)).getOrDefault(batchId, BigDecimal.ZERO)));
    }

    private static MarunthagamException noBatch() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BATCH_NOT_FOUND", "This batch doesn't exist.");
    }

    private DamagedLineResponse line(Row r) {
        BigDecimal cost = StockRules.unitCost(r.landedCost(), r.purchaseRate());
        return mapper.toLine(r, cost, StockRules.batchValue(r.damagedQty(), cost));
    }
}
