package com.setupsworks.marunthagam.modules.compliance.api;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * What counter billing asks before it sells restricted medicines (CMP-09): for each medicine on the bill, the steps the
 * pharmacy recorded in Drug classification, any ACTIVE banned or recalled entry and the NPPA ceiling price in force
 * today. Advisory: it never refuses a sale; the caller decides what to show. No permission of its own (a cashier does
 * not hold {@code compliance.alerts.view}); the tenant is the signed-in token's, so another business's medicine is
 * simply not returned. An unrecorded choice is {@link Status#NOT_CONFIRMED}, never a default yes or no.
 */
public interface RestrictedSaleAlerts {

    enum Status {
        REQUIRED, NOT_REQUIRED, NOT_CONFIRMED
    }

    /** One step: {@code key} is PRESCRIPTION_REQUIRED, REGISTER_REQUIRED or RETENTION; {@code years} only on retention. */
    record Step(String key, Status status, Integer years, String text) {
    }

    record BannedMatch(String kind, String title, String batchNo, String referenceNo, int entryCount) {
    }

    record Ceiling(String ceilingPrice, LocalDate validFrom, LocalDate validTo, String notificationNo) {
    }

    /** {@code steps} is empty for an unrestricted medicine; {@code banned} and {@code ceiling} are null when none applies. */
    record Alert(UUID itemId, String name, boolean restricted, String scheduleCode, List<Step> steps,
            BannedMatch banned, Ceiling ceiling) {
    }

    /** One alert per known medicine of the signed-in business, in the order asked (duplicates once). */
    List<Alert> forItems(Collection<UUID> itemIds);
}
