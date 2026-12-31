package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.domain.ValuationGroup;
import com.setupsworks.marunthagam.modules.inventory.domain.ValuationRules;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationStore.Totals;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock valuation (/inventory/valuation, INV-10), read only, needs {@code inventory.valuation.view}. The stock on a past
 * date is the ledger replayed up to the end of that day, valued by the method
 * chosen in the setting {@code stock.valuation_method}: each batch at its own cost, weighted average, or FIFO). Rules (builder's, Prakalya to confirm): see {@link ValuationRules}; free goods are already inside
 * the landed cost.
 */
@Service
public class ValuationService {

    public static final String VIEW = "inventory.valuation.view";

    private final ValuationStore store;
    private final StockStore stock;
    private final PermissionChecker permissions;
    private final SettingsFacade settings;
    private final Clock clock;

    ValuationService(ValuationStore store, StockStore stock, PermissionChecker permissions,
            SettingsFacade settings, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.permissions = permissions;
        this.settings = settings;
        this.clock = clock;
    }

    /** {@code qty} and {@code value} are 4-decimal strings; {@code missingCostBatches} batches have no known cost. */
    public record ValuationLine(String key, String label, String qty, String value, long batchCount,
            long missingCostBatches) {
    }

    /** Over the whole filtered set, not just the page. */
    public record ValuationTotals(String qty, String value, long batchCount, long missingCostBatches) {
    }

    /** API_GUIDELINES.md page envelope, with the lines called {@code groups}. */
    public record ValuationPage(LocalDate asOn, String method, ValuationGroup groupBy, List<ValuationLine> groups,
            ValuationTotals totals, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public ValuationPage valuation(LocalDate asOn, UUID branchId, ValuationGroup groupBy, String q, int page,
            int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = StockRules.today(clock);
        LocalDate date = asOn == null ? today : asOn;
        if (ValuationRules.inTheFuture(date, today)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_AS_ON_DATE_INVALID",
                    "Pick today or an earlier date: stock can't be valued in the future.");
        }
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        ValuationGroup by = groupBy == null ? ValuationGroup.BRANCH : groupBy;
        java.time.Instant cutoff = ValuationRules.cutoff(date);
        Totals totals = store.totals(tenantId, cutoff, branchId, search, by);
        long offset = (long) page * size;
        List<ValuationLine> rows = offset >= totals.groupCount() ? List.of()
                : store.groups(tenantId, cutoff, branchId, search, by, (int) offset, size).stream()
                        .map(g -> new ValuationLine(g.key(), g.label(), StockRules.text(g.qty()),
                                StockRules.text(g.value()), g.batchCount(), g.missingCostBatches()))
                        .toList();
        return new ValuationPage(date, settings.option(ValuationRules.METHOD_SETTING), by, rows,
                new ValuationTotals(StockRules.text(totals.qty()), StockRules.text(totals.value()),
                        totals.batchCount(), totals.missingCostBatches()),
                page, size, totals.groupCount(), StockService.pages(totals.groupCount(), size));
    }
}
