package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.dto.request.MovementDirection;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementRules.Period;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementRules;
import com.setupsworks.marunthagam.modules.inventory.domain.MovementType;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MovementEntryResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MovementPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MovementSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.MovementMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementQueries.Filter;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementQueries.Summary;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.security.TenantContext;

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

    private final MovementQueries store;
    private final StockQueries stock;
    private final InventoryLimitsProperties limits;
    private final Clock clock;
    private final MovementMapper mapper;

    StockMovementService(MovementQueries store, StockQueries stock, InventoryLimitsProperties limits,
            Clock clock, MovementMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.stock = stock;
        this.limits = limits;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MovementPageResponse list(LocalDate from, LocalDate to, String type, MovementDirection direction, UUID itemId,
            String q, UUID branchId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        Period period = MovementRules.period(from, to, StockRules.today(clock), limits.movementDefaultDays());
        if (period.inverted()) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_DATE_RANGE_INVALID",
                    "The 'from' date must not be after the 'to' date.");
        }
        if (period.tooLong(limits.movementMaxRangeDays())) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_DATE_RANGE_INVALID",
                    "Pick a period of at most " + limits.movementMaxRangeDays() + " days.");
        }
        String typeName = null;
        if (type != null && !type.isBlank()) {
            typeName = MovementType.parse(type.trim()).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                    "INVENTORY_MOVEMENT_TYPE_INVALID", "Pick a movement type from the list.")).name();
        }
        String search = StockService.search(q);
        if (itemId != null && stock.item(tenantId, itemId).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        Filter filter = new Filter(tenantId, period.start(), period.endExclusive(), typeName,
                direction == null ? MovementDirection.ALL : direction, itemId, branchId, search);
        Summary summary = store.summary(filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<MovementEntryResponse> rows = offset >= summary.count() ? List.of()
                : store.page(filter, (int) offset, size).stream()
                        .map(mapper::toEntry)
                        .toList();
        return new MovementPageResponse(period.from(), period.to(), MovementType.names(), rows, page, size, summary.count(),
                StockService.pages(summary.count(), size),
                new MovementSummaryResponse(StockRules.text(summary.inQty()), StockRules.text(summary.outQty()),
                        StockRules.text(summary.inQty().subtract(summary.outQty())), summary.count()));
    }
}
