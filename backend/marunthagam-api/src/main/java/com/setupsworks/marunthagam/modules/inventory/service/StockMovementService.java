package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementDirection;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementRules;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementRules.Period;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementType;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementStore;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementStore.Filter;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementStore.Summary;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The stock movement history (/inventory/movements, INV-02 + RPT-04), read only. Needs {@code inventory.stock.view};
 * the tenant comes from the token. Lists the ledger's rows of a period, newest first, with the totals of the whole
 * filtered set. The period is whole Asia/Kolkata days, both ends included (see {@link MovementRules}); its default
 * and its longest length come from {@link InventoryLimitsProperties}. A user's branch restriction (user_branch) is not
 * applied yet, like the rest of the stock reads.
 */
@Service
public class StockMovementService {

    private final MovementStore store;
    private final StockStore stock;
    private final InventoryLimitsProperties limits;
    private final PermissionChecker permissions;
    private final Clock clock;

    StockMovementService(MovementStore store, StockStore stock, InventoryLimitsProperties limits,
            PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.limits = limits;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** {@code qtyChange} is signed text with 4 dp ("-3.0000"); {@code sourceNo} is the document number when known. */
    public record MovementEntry(UUID id, Instant occurredAt, String movementType, String qtyChange, UUID batchId,
            String batchNo, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            String sourceType, UUID sourceId, String sourceNo) {
    }

    /** Over the whole filtered set: {@code outQty} is a positive number, {@code netQty = inQty - outQty}. */
    public record MovementSummary(String inQty, String outQty, String netQty, long movementCount) {
    }

    /** API_GUIDELINES.md page envelope plus the resolved period, the allowed types and the summary. */
    public record MovementPage(LocalDate from, LocalDate to, List<String> types, List<MovementEntry> items, int page,
            int size, long totalItems, int totalPages, MovementSummary summary) {
    }

    @Transactional(readOnly = true)
    public MovementPage list(LocalDate from, LocalDate to, String type, MovementDirection direction, UUID itemId,
            String q, UUID branchId, int page, int size) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Period period = MovementRules.period(from, to, StockRules.today(clock), limits.movementDefaultDays());
        if (period.inverted()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_DATE_RANGE_INVALID",
                    "The 'from' date must not be after the 'to' date.");
        }
        if (period.tooLong(limits.movementMaxRangeDays())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_DATE_RANGE_INVALID",
                    "Pick a period of at most " + limits.movementMaxRangeDays() + " days.");
        }
        String typeName = null;
        if (type != null && !type.isBlank()) {
            typeName = MovementType.parse(type.trim()).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                    "INVENTORY_MOVEMENT_TYPE_INVALID", "Pick a movement type from the list.")).name();
        }
        String search = StockService.search(q);
        if (itemId != null && stock.item(tenantId, itemId).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        Filter filter = new Filter(tenantId, period.start(), period.endExclusive(), typeName,
                direction == null ? MovementDirection.ALL : direction, itemId, branchId, search);
        Summary summary = store.summary(filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<MovementEntry> rows = offset >= summary.count() ? List.of()
                : store.page(filter, (int) offset, size).stream()
                        .map(r -> new MovementEntry(r.id(), r.occurredAt(), r.movementType(),
                                StockRules.text(r.qtyChange()), r.batchId(), r.batchNo(), r.itemId(), r.itemCode(),
                                r.itemName(), r.branchId(), r.branchName(), r.sourceType(), r.sourceId(),
                                r.sourceNo()))
                        .toList();
        return new MovementPage(period.from(), period.to(), MovementType.names(), rows, page, size, summary.count(),
                StockService.pages(summary.count(), size),
                new MovementSummary(StockRules.text(summary.inQty()), StockRules.text(summary.outQty()),
                        StockRules.text(summary.inQty().subtract(summary.outQty())), summary.count()));
    }
}
