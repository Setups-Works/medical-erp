package com.setupsworks.marunthagam.modules.inventory.service;

import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentReasonPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentReasonResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockAdjustmentMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The reasons a stock adjustment can give: a platform list, the same for every tenant. */
@Service
public class StockAdjustmentReasonService {

    private final StockAdjustmentQueries store;
    private final StockAdjustmentMapper mapper;

    StockAdjustmentReasonService(StockAdjustmentQueries store, StockAdjustmentMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public StockAdjustmentReasonPageResponse list() {
        List<StockAdjustmentReasonResponse> items = store.activeReasons().stream().map(mapper::toReason).toList();
        return new StockAdjustmentReasonPageResponse(items, 0, Math.max(items.size(), 1), items.size(), 1);
    }
}
