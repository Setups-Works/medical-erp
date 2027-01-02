package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.purchase.domain.PriceChange;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PriceAnalysisFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceHistoryResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceItemPageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceItemSummaryResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.PriceAnalysisMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisRepository.ItemRow;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceScope;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Posted purchase rates by medicine, supplier and time (/purchase/price-analysis). Read only. */
@Service
public class PriceAnalysisService {

    private final PriceAnalysisRepository prices;
    private final PurchaseItemRepository items;
    private final PriceAnalysisMapper mapper;

    PriceAnalysisService(PriceAnalysisRepository prices, PurchaseItemRepository items, PriceAnalysisMapper mapper) {
        this.prices = prices;
        this.items = items;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PriceItemPageResponse items(PriceAnalysisFilter f, int page, int size) {
        PriceScope scope = scope(f, null);
        long total = prices.countItems(scope);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<PriceItemSummaryResponse> rows = offset >= total ? List.of()
                : prices.findItems(scope, offset, size).stream().map(this::item).toList();
        return new PriceItemPageResponse(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    /** The totals are of everything the filters match, whichever page of the history is shown. */
    @Transactional(readOnly = true)
    public PriceDetailResponse detail(UUID itemId, PriceAnalysisFilter f, int page, int size) {
        PriceScope scope = scope(f, itemId);
        if (items.findByTenantIdAndId(scope.tenantId(), itemId).isEmpty()) {
            throw PurchaseErrors.notFound("PURCHASE_PRICE_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        long total = prices.countHistory(scope);
        long offset = (long) page * size;
        List<PriceHistoryResponse> rows = offset >= total ? List.of()
                : prices.findHistory(scope, offset, size).stream()
                        .map(r -> mapper.toHistory(r, PriceChange.percent(r.getPreviousRate(), r.getRate()))).toList();
        int pages = (int) ((total + size - 1) / size);
        return prices.findItems(scope, 0, 1).stream().findFirst().map(this::item)
                .map(i -> new PriceDetailResponse(itemId, i.itemCode(), i.itemName(), i.lowestRate(), i.highestRate(),
                        i.latestRate(), i.supplierCount(), total, rows, page, size, total, pages))
                .orElseGet(() -> new PriceDetailResponse(itemId, null, null, null, null, null, 0, total, rows, page,
                        size, total, pages));
    }

    private PriceItemSummaryResponse item(ItemRow r) {
        return mapper.toItem(r, PriceChange.percent(r.getPreviousRate(), r.getLatestRate()));
    }

    private static PriceScope scope(PriceAnalysisFilter f, UUID itemId) {
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw PurchaseErrors.invalid("PURCHASE_PRICE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        return new PriceScope(TenantContext.requireTenantId(), itemId, f.supplierId(), f.branchId(), f.from(), f.to(),
                SearchText.contains(f.q() == null ? "" : f.q().trim()));
    }
}
