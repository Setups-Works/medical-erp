package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.inventory.domain.LocationStockRules;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementType;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.LocationStockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.LocationStockStore.BatchInfo;
import com.setupsworks.marunthagam.modules.inventory.repository.LocationStockStore.Filter;
import com.setupsworks.marunthagam.modules.inventory.repository.LocationStockStore.Move;
import com.setupsworks.marunthagam.modules.inventory.repository.LocationStockStore.WarehouseInfo;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock by location (MKT-06, /inventory/warehouses): what each warehouse of a branch holds, and moving stock between two
 * locations of the same branch. Stock stays a ledger: a move is one immutable document plus two ledger rows (TRANSFER_OUT
 * at the source, TRANSFER_IN at the target, source LOCATION_MOVE) written in one transaction under the batch's balance
 * lock. They cancel out, so the branch's balance and the nightly reconciliation are unaffected.
 *
 * <p>Rules chosen by the builder (R-09 style, confidence C, no legal source needed: this is an internal bookkeeping
 * rule): stock is held "not assigned" until someone moves it into a warehouse; a move stays inside one branch; the
 * target must be an active warehouse of that branch (the source may be inactive, so a closed godown can be emptied); a
 * location never goes below zero; stock of any batch status may be moved (a blocked or expired batch can be sent to a
 * quarantine room).
 */
@Service
public class LocationStockService {

    public static final String VIEW = "inventory.stock.view";
    public static final String MANAGE = "inventory.location.manage";
    private static final int MIN_SEARCH = 2;

    private final LocationStockStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    LocationStockService(LocationStockStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record LocationLine(UUID batchId, String batchNo, java.time.LocalDate expiryDate, UUID itemId,
            String itemCode, String itemName, UUID branchId, String branchName, UUID warehouseId, String warehouseCode,
            String warehouseName, boolean coldRoom, String qty) {
    }

    /** {@code warehouseId} null = stock not assigned to a warehouse. */
    public record LocationTotal(UUID warehouseId, String warehouseCode, String warehouseName, String qty,
            long batches) {
    }

    public record LocationStockPage(List<LocationLine> items, int page, int size, long totalItems, int totalPages,
            List<LocationTotal> totals) {
    }

    public record NewMove(UUID batchId, UUID fromWarehouseId, UUID toWarehouseId, String qty, String note) {
    }

    public record LocationMoveView(UUID id, UUID branchId, UUID batchId, String batchNo, UUID fromWarehouseId,
            UUID toWarehouseId, String qty, String note, Instant createdAt) {
    }

    public record Moved(LocationMoveView move, boolean replayed) {
    }

    @Transactional(readOnly = true)
    public LocationStockPage list(UUID branchId, UUID warehouseId, boolean unassigned, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (branchId != null && !store.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "That branch doesn't exist.");
        }
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        Filter f = new Filter(tenantId, branchId, warehouseId, unassigned && warehouseId == null, search);
        long total = store.count(f);
        List<LocationLine> items = store.page(f, page * size, size).stream().map(r -> new LocationLine(r.batchId(),
                r.batchNo(), r.expiryDate(), r.itemId(), r.itemCode(), r.itemName(), r.branchId(), r.branchName(),
                r.warehouseId(), r.warehouseCode(), r.warehouseName(), r.coldRoom(), StockRules.text(r.qty()))).toList();
        List<LocationTotal> totals = store.totals(f).stream().map(t -> new LocationTotal(t.warehouseId(),
                t.warehouseCode(), t.warehouseName(), StockRules.text(t.qty()), t.batches())).toList();
        return new LocationStockPage(items, page, size, total, (int) Math.ceil(total / (double) size), totals);
    }

    @Transactional
    public Moved move(NewMove cmd, String idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));

        List<Map<String, String>> errors = new ArrayList<>();
        Optional<BigDecimal> parsed = LocationStockRules.parseQty(cmd.qty());
        if (parsed.isEmpty()) {
            errors.add(Map.of("field", "qty", "code", "PATTERN",
                    "message", "Use a number above 0 with up to 4 decimals, like 12 or 2.5."));
        }
        String note = cmd.note() == null || cmd.note().isBlank() ? null : LocationStockRules.tidy(cmd.note());
        if (note != null && (note.length() < LocationStockRules.NOTE_MIN || note.length() > LocationStockRules.NOTE_MAX)) {
            errors.add(Map.of("field", "note", "code", "SIZE", "message", "The note must be "
                    + LocationStockRules.NOTE_MIN + " to " + LocationStockRules.NOTE_MAX + " characters."));
        }
        if (!errors.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Some request values are not valid.").setProperty("errors", errors);
        }
        BigDecimal qty = parsed.orElseThrow();
        if (LocationStockRules.sameLocation(cmd.fromWarehouseId(), cmd.toWarehouseId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_LOCATION_SAME",
                    "Choose two different locations.");
        }
        String hash = LocationStockRules.requestHash(cmd.batchId(), cmd.fromWarehouseId(), cmd.toWarehouseId(), qty, note);

        if (idempotencyKey != null) {
            store.lockKey(tenantId, userId, idempotencyKey);
            Optional<Move> earlier = store.findByKey(tenantId, userId, idempotencyKey);
            if (earlier.isPresent()) {
                if (!hash.equals(earlier.get().requestHash())) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_IDEMPOTENCY_KEY_REUSED",
                            "This Idempotency-Key was already used for a different move.");
                }
                return new Moved(view(tenantId, earlier.get()), true); // the original, never a second move
            }
        }

        // Another tenant's batch or warehouse is "not found", never "forbidden".
        BatchInfo batch = store.batch(tenantId, cmd.batchId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "INVENTORY_BATCH_NOT_FOUND", "That batch doesn't exist."));
        requireInBranch(tenantId, cmd.fromWarehouseId(), batch.branchId(), false);
        requireInBranch(tenantId, cmd.toWarehouseId(), batch.branchId(), true);

        Instant now = clock.instant();
        // The batch's balance row is the lock every writer of this batch takes, so two moves cannot both take the last unit.
        store.lockBatch(tenantId, batch.id(), userId, now);
        BigDecimal onHand = store.onHand(tenantId, batch.id(), cmd.fromWarehouseId());
        if (LocationStockRules.remainingAfter(onHand, qty).isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_LOCATION_INSUFFICIENT",
                    "Batch " + batch.batchNo() + " has only " + StockRules.text(onHand) + " in that location.");
        }
        UUID id = store.insertMove(tenantId, batch.branchId(), batch.id(), cmd.fromWarehouseId(), cmd.toWarehouseId(),
                qty, note, idempotencyKey, idempotencyKey == null ? null : hash, userId, now);
        store.insertMovement(tenantId, batch.branchId(), batch.id(), cmd.fromWarehouseId(), qty.negate(),
                MovementType.TRANSFER_OUT.name(), LocationStockRules.SOURCE_LOCATION_MOVE, id, userId, now);
        store.insertMovement(tenantId, batch.branchId(), batch.id(), cmd.toWarehouseId(), qty,
                MovementType.TRANSFER_IN.name(), LocationStockRules.SOURCE_LOCATION_MOVE, id, userId, now);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("batchId", batch.id());
        after.put("from", cmd.fromWarehouseId() == null ? "not assigned" : cmd.fromWarehouseId());
        after.put("to", cmd.toWarehouseId() == null ? "not assigned" : cmd.toWarehouseId());
        after.put("qty", StockRules.text(qty));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_LOCATION_MOVE, id,
                "Moved " + StockRules.text(qty) + " of batch " + batch.batchNo() + " between locations").after(after));
        return new Moved(view(tenantId, store.findMove(tenantId, id).orElseThrow()), false);
    }

    private void requireInBranch(UUID tenantId, UUID warehouseId, UUID branchId, boolean mustBeActive) {
        if (warehouseId == null) {
            return;
        }
        WarehouseInfo w = store.warehouse(tenantId, warehouseId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "INVENTORY_LOCATION_NOT_FOUND", "That warehouse doesn't exist."));
        if (!w.branchId().equals(branchId)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_LOCATION_OTHER_BRANCH",
                    "Stock can only move between the warehouses of its own branch.");
        }
        if (mustBeActive && !w.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_LOCATION_INACTIVE",
                    "Warehouse " + w.name() + " is inactive. Choose an active one.");
        }
    }

    private LocationMoveView view(UUID tenantId, Move m) {
        String batchNo = store.batch(tenantId, m.batchId()).map(BatchInfo::batchNo).orElse("");
        return new LocationMoveView(m.id(), m.branchId(), m.batchId(), batchNo, m.fromWarehouseId(), m.toWarehouseId(),
                StockRules.text(m.qty()), m.note(), m.createdAt());
    }
}
