package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PendingOrderLinePageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PendingOrderLineResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.PendingOrderLineMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenLineFilter;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenOrderLineRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pending purchase order lines (PUR-19): what is still to come on issued orders, per supplier and medicine. Read only.
 * ⚠ Lists every branch of the tenant, like the order list.
 */
@Service
public class PendingOrderLineService {

    private static final int MIN_SEARCH = 2;

    private final OpenOrderLineRepository lines;
    private final PendingOrderLineMapper mapper;

    PendingOrderLineService(OpenOrderLineRepository lines, PendingOrderLineMapper mapper) {
        this.lines = lines;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PendingOrderLinePageResponse list(UUID supplierId, UUID branchId, String q, List<UUID> orderIds, int page,
            int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = q == null ? "" : SearchText.tidy(q);
        if (!search.isEmpty() && search.length() < MIN_SEARCH) {
            throw PurchaseErrors.invalid("PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        OpenLineFilter filter = new OpenLineFilter(tenantId, supplierId, branchId, SearchText.contains(search),
                orderIds);
        long total = lines.countLines(filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<PendingOrderLineResponse> rows = offset >= total ? List.of()
                : lines.findLines(filter, offset, size).stream().map(mapper::toResponse).toList();
        return new PendingOrderLinePageResponse(rows, page, size, total, (int) ((total + size - 1) / size));
    }
}
