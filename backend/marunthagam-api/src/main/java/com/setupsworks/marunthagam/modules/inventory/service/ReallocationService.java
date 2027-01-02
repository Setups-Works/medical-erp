package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReallocationResultResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReallocationSuggestionResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.ReallocationMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.ReallocationQueries.Sales;
import com.setupsworks.marunthagam.modules.inventory.repository.ReallocationQueries.Stock;
import com.setupsworks.marunthagam.modules.inventory.repository.ReallocationQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock reallocation (INV-22): where stock that will not sell at one branch could go. For each medicine at each branch the
 * person works at, stock that expires within the near-expiry window, or that has not sold for {@code nonMovingDays}, is offered
 * to the branch that sells the medicine and is short of it (what its recent daily sales need for {@code coverDays}, less what it
 * holds), else to the head office (the warehouse). A branch that would sell the expiring stock itself before it expires is left alone.
 * Read-only: "Create the transfer" on the page uses the stock transfer API (inventory.transfer.manage), which re-checks the stock.
 * Needs inventory.reallocation.view. Rules (builder's, confidence C): whole packs only, one destination per suggestion, the
 * largest need first.
 */
@Service
public class ReallocationService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    static final List<String> REASONS = List.of("SHORT_EXPIRY", "NON_MOVING");

    private final ReallocationQueries store;
    private final ReallocationProperties properties;
    private final InventoryProperties inventory;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final Clock clock;
    private final ReallocationMapper mapper;

    ReallocationService(ReallocationQueries store, ReallocationProperties properties, InventoryProperties inventory, BranchDirectory branches,
            BranchAccess branchAccess, Clock clock, ReallocationMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.properties = properties;
        this.inventory = inventory;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ReallocationResultResponse suggestions(UUID fromBranchId, String reason) {
        UUID tenantId = TenantContext.requireTenantId();
        String why = reason == null || reason.isBlank() ? null : reason.trim().toUpperCase(Locale.ROOT);
        if (why != null && !REASONS.contains(why)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_REALLOCATION_REASON_INVALID", "Reason must be SHORT_EXPIRY or NON_MOVING.");
        }
        List<BranchSummary> all = branches.branches(tenantId);
        Map<UUID, BranchSummary> byId = new HashMap<>();
        all.forEach(b -> byId.put(b.id(), b));
        Set<UUID> mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchSummary::id).toList());
        if (fromBranchId != null && !mine.contains(fromBranchId)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_REALLOCATION_BRANCH_INVALID", "Choose one of the branches you work at.");
        }
        BranchSummary warehouse = all.stream().filter(BranchSummary::headOffice).findFirst().orElse(null);
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        Instant now = clock.instant();
        int window = properties.demandWindowDays();
        Map<String, Stock> stock = new HashMap<>();
        List<Stock> rows = store.stock(tenantId, today, today.plusDays(inventory.nearExpiryDays()));
        rows.forEach(s -> stock.put(key(s.branchId(), s.itemId()), s));
        Map<String, Sales> sales = new HashMap<>();
        store.sales(tenantId, now.minus(window, ChronoUnit.DAYS), now.minus(properties.nonMovingDays(), ChronoUnit.DAYS))
                .forEach(s -> sales.put(key(s.branchId(), s.itemId()), s));
        // Who sells each medicine: the branches with recent sales of it.
        Map<UUID, List<Sales>> sellers = new HashMap<>();
        sales.values().stream().filter(s -> s.soldInWindow().signum() > 0).forEach(s -> sellers.computeIfAbsent(s.itemId(), k -> new ArrayList<>()).add(s));

        List<ReallocationSuggestionResponse> out = new ArrayList<>();
        for (Stock s : rows) {
            if (!mine.contains(s.branchId()) || (fromBranchId != null && !fromBranchId.equals(s.branchId()))) {
                continue;
            }
            Sales own = sales.get(key(s.branchId(), s.itemId()));
            boolean nonMoving = own == null || own.lastSale() == null || own.lastSale().isBefore(now.minus(properties.nonMovingDays(), ChronoUnit.DAYS));
            boolean shortExpiry = s.shortQty().signum() > 0;
            long daysToExpiry = ChronoUnit.DAYS.between(today, s.earliestExpiry());
            BigDecimal ownPerDay = perDay(own, window);
            // Selling it here before it expires: nothing to move.
            if (shortExpiry && !nonMoving && ownPerDay.multiply(BigDecimal.valueOf(Math.max(daysToExpiry, 0))).compareTo(s.shortQty()) >= 0) {
                continue;
            }
            if (!shortExpiry && !nonMoving) {
                continue;
            }
            String code = shortExpiry ? "SHORT_EXPIRY" : "NON_MOVING";
            if (why != null && !why.equals(code)) {
                continue;
            }
            BigDecimal movable = (nonMoving ? s.onHand() : s.shortQty()).setScale(0, RoundingMode.DOWN);
            if (movable.signum() <= 0) {
                continue;
            }
            // The branch that sells it and is shortest of it.
            UUID best = null;
            BigDecimal bestNeed = BigDecimal.ZERO;
            BigDecimal bestPerDay = BigDecimal.ZERO;
            BigDecimal bestHeld = BigDecimal.ZERO;
            for (Sales d : sellers.getOrDefault(s.itemId(), List.of())) {
                if (d.branchId().equals(s.branchId()) || !byId.containsKey(d.branchId())) {
                    continue;
                }
                Stock there = stock.get(key(d.branchId(), s.itemId()));
                BigDecimal held = there == null ? BigDecimal.ZERO : there.onHand();
                BigDecimal perDay = perDay(d, window);
                BigDecimal need = perDay.multiply(BigDecimal.valueOf(properties.coverDays())).subtract(held).setScale(0, RoundingMode.DOWN);
                if (need.compareTo(bestNeed) > 0) {
                    best = d.branchId();
                    bestNeed = need;
                    bestPerDay = perDay;
                    bestHeld = held;
                }
            }
            UUID to;
            BigDecimal qty;
            boolean toWarehouse = false;
            if (best != null) {
                to = best;
                qty = movable.min(bestNeed);
            } else if (warehouse != null && !warehouse.id().equals(s.branchId())) {
                to = warehouse.id();
                qty = movable;
                toWarehouse = true;
                Stock there = stock.get(key(to, s.itemId()));
                bestHeld = there == null ? BigDecimal.ZERO : there.onHand();
                bestPerDay = BigDecimal.ZERO;
            } else {
                continue;
            }
            if (qty.signum() <= 0) {
                continue;
            }
            out.add(mapper.toSuggestion(s, byId.get(s.branchId()).name(), byId.get(to), toWarehouse, code, qty, bestHeld, bestPerDay, daysToExpiry));
        }
        // Soonest expiry first, then the largest quantity.
        out.sort(Comparator.comparing(ReallocationSuggestionResponse::daysToExpiry).thenComparing(ReallocationSuggestionResponse::itemName, String.CASE_INSENSITIVE_ORDER));
        boolean cut = out.size() > properties.limit();
        return new ReallocationResultResponse(cut ? out.subList(0, properties.limit()) : out, cut, inventory.nearExpiryDays(), properties.nonMovingDays(), window, properties.coverDays());
    }

    private static BigDecimal perDay(Sales s, int window) {
        return s == null || s.soldInWindow().signum() <= 0 ? BigDecimal.ZERO : s.soldInWindow().divide(BigDecimal.valueOf(window), new MathContext(10, RoundingMode.HALF_UP));
    }

    private static String key(UUID branch, UUID item) {
        return branch + ":" + item;
    }
}
