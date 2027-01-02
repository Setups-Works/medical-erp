package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.repository.StockAlertQueries;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;

import org.springframework.stereotype.Service;

/**
 * LOW_STOCK (NTF-05): a medicine whose stock in ACTIVE batches (blocked and recalled stock cannot be sold, so it does
 * not count) is at or under the reorder level set for that branch. Raised again each ISO week while it stays low, so a
 * medicine that is never reordered keeps reminding, but only weekly. Tells the people who may see the Low stock page.
 */
@Service
class LowStockAlertSource implements AlertSource {

    static final String CODE = "LOW_STOCK";

    private final StockAlertQueries store;
    private final AlertRecipients recipients;

    LowStockAlertSource(StockAlertQueries store, AlertRecipients recipients) {
        this.store = store;
        this.recipients = recipients;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> scan(UUID tenantId, Integer threshold, LocalDate today, Instant now) {
        List<StockAlertQueries.LowItem> low = store.lowStock(tenantId);
        if (low.isEmpty()) {
            return List.of();
        }
        List<UUID> people = recipients.holdersOf(tenantId, "inventory.lowstock.view");
        String week = AlertSource.week(today);
        return low.stream().map(i -> new Finding(i.itemId() + ":" + i.branchId() + ":" + week, people,
                new Notice(CODE, Severity.WARNING, AlertSource.cut("Low stock: " + i.itemName(), 120),
                        AlertSource.cut(i.itemName() + " has " + i.onHand().stripTrailingZeros().toPlainString()
                                + " left at " + i.branchName() + " (reorder level "
                                + i.minQty().stripTrailingZeros().toPlainString() + ").", 500),
                        "/inventory/low-stock"))).toList();
    }
}
