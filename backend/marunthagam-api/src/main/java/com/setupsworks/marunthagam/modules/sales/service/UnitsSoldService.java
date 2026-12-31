package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.UnitsSold;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link UnitsSold} from the same posted-invoice figures as the item-wise sales report. */
@Service
class UnitsSoldService implements UnitsSold {

    private static final int MAX_ITEMS = 20_000;

    private final SalesHistory sales;

    UnitsSoldService(SalesHistory sales) {
        this.sales = sales;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> unitsSold(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        sales.itemSales(tenantId, new SalesHistory.ItemFilter(branchId, from, to, null), 0, MAX_ITEMS)
                .forEach(r -> out.put(r.itemId(), r.qty().add(r.freeQty())));
        return out;
    }
}
