package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.ValuationGroup;
import com.setupsworks.marunthagam.modules.inventory.domain.ValuationRules;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ValuationLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ValuationPageResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.ValuationMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationQueries.Totals;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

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

    private final ValuationQueries store;
    private final StockQueries stock;
    private final SettingsFacade settings;
    private final Clock clock;
    private final ValuationMapper mapper;

    ValuationService(ValuationQueries store, StockQueries stock, SettingsFacade settings, Clock clock, ValuationMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.stock = stock;
        this.settings = settings;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ValuationPageResponse valuation(LocalDate asOn, UUID branchId, ValuationGroup groupBy, String q, int page,
            int size) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = StockRules.today(clock);
        LocalDate date = asOn == null ? today : asOn;
        if (ValuationRules.inTheFuture(date, today)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_AS_ON_DATE_INVALID",
                    "Pick today or an earlier date: stock can't be valued in the future.");
        }
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        ValuationGroup by = groupBy == null ? ValuationGroup.BRANCH : groupBy;
        java.time.Instant cutoff = ValuationRules.cutoff(date);
        Totals totals = store.totals(tenantId, cutoff, branchId, search, by);
        long offset = (long) page * size;
        List<ValuationLineResponse> rows = offset >= totals.groupCount() ? List.of()
                : store.groups(tenantId, cutoff, branchId, search, by, (int) offset, size).stream()
                        .map(mapper::toLine)
                        .toList();
        return new ValuationPageResponse(date, settings.option(ValuationRules.METHOD_SETTING), by, rows,
                mapper.toTotals(totals),
                page, size, totals.groupCount(), StockService.pages(totals.groupCount(), size));
    }
}
