package com.setupsworks.marunthagam.modules.sales.api;

import java.util.Collection;
import java.util.UUID;

/**
 * Asked before a bill is posted (POS-06). Implemented by {@code compliance} (which already depends on sales, so the
 * dependency points this way).
 */
public interface PrescriptionCheck {

    /** Throws a Problem Details error when a medicine needs a prescription and this one does not do. */
    void enforce(UUID branchId, Collection<UUID> itemIds, UUID prescriptionId);

    /**
     * Links the prescription the bill was made from to that bill, inside the posting transaction, so the schedule
     * register shows its bill number. A prescription already linked to an earlier sale keeps that link.
     */
    void attach(UUID prescriptionId, UUID invoiceId, String docNo);
}
