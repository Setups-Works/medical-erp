package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.repository.SaleStockQueries.Facts;
import com.setupsworks.marunthagam.modules.inventory.repository.SaleStockQueries;

import org.springframework.stereotype.Component;

/**
 * The last check before a sale takes stock, whatever screen it came from: a blocked, recalled, expired or prohibited
 * batch never leaves by a sale. Returning it to the supplier or writing it off goes another way and stays possible.
 */
@Component
class SaleBatchGuard {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final SaleStockQueries store;
    private final ProhibitedStock prohibited;
    private final Clock clock;

    SaleBatchGuard(SaleStockQueries store, ProhibitedStock prohibited, Clock clock) {
        this.store = store;
        this.prohibited = prohibited;
        this.clock = clock;
    }

    /**
     * {@code checkExpiry} false: the counter already checked the expiry on the day the bill was issued, which for a bill
     * kept offline is not today.
     */
    void check(UUID tenantId, UUID branchId, Collection<UUID> batchIds, boolean checkExpiry) {
        if (batchIds.isEmpty()) {
            return;
        }
        List<Facts> batches = store.lockFacts(tenantId, branchId, batchIds);
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        List<ProhibitedStock.Entry> listed = prohibited.active(tenantId, batches.stream().map(Facts::itemId).distinct().toList());
        for (Facts b : batches) {
            if (!"ACTIVE".equals(b.status())) {
                throw refuse("INVENTORY_BATCH_BLOCKED", "Batch " + b.batchNo() + " is "
                        + ("RECALLED".equals(b.status()) ? "recalled" : "blocked") + ", so it can't be sold.", b.id());
            }
            if (checkExpiry && b.expiry().isBefore(today)) {
                throw refuse("INVENTORY_BATCH_EXPIRED", "Batch " + b.batchNo() + " has expired, so it can't be sold.", b.id());
            }
            ProhibitedStock.covering(listed, b.itemId(), b.batchNo()).ifPresent(e -> {
                throw refuse("INVENTORY_ITEM_PROHIBITED", e.itemName() + " " + e.reason() + ", so it can't be sold.", b.id());
            });
        }
    }

    private static MarunthagamException refuse(String code, String message, UUID batchId) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message)
                .setProperty("batchId", batchId.toString());
    }
}
