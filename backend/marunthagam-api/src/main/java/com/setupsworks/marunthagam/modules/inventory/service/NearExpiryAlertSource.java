package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.format.DateTimeFormatter;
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
 * NEAR_EXPIRY (NTF-05): an ACTIVE batch with stock that expires within the business's number of days (today included).
 * One notice per batch and expiry date, once. Already-expired stock is not raised here: the Expired stock page owns
 * it. A first run on a big catalogue is spread over several runs by the evaluator's per-run cap. Tells the people who
 * may see stock.
 */
@Service
class NearExpiryAlertSource implements AlertSource {

    static final String CODE = "NEAR_EXPIRY";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final StockAlertQueries store;
    private final AlertRecipients recipients;

    NearExpiryAlertSource(StockAlertQueries store, AlertRecipients recipients) {
        this.store = store;
        this.recipients = recipients;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> scan(UUID tenantId, Integer threshold, LocalDate today, Instant now) {
        if (threshold == null) {
            return List.of();
        }
        List<StockAlertQueries.ExpiringBatch> batches = store.expiring(tenantId, today, today.plusDays(threshold));
        if (batches.isEmpty()) {
            return List.of();
        }
        List<UUID> people = recipients.holdersOf(tenantId, "inventory.stock.view");
        return batches.stream().map(b -> new Finding(b.batchId() + ":" + b.expiryDate(), people,
                new Notice(CODE, Severity.WARNING, AlertSource.cut("Near expiry: " + b.itemName(), 120),
                        AlertSource.cut("Batch " + b.batchNo() + " of " + b.itemName() + " expires on "
                                + DATE.format(b.expiryDate()) + " with " + b.qty().stripTrailingZeros().toPlainString()
                                + " in stock at " + b.branchName() + ".", 500),
                        "/inventory/expiry"))).toList();
    }
}
