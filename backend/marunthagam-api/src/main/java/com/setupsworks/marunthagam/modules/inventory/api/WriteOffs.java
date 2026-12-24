package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Approved stock adjustments that took stock out (write-offs), for the stock destruction register (CMP-14, in compliance). Read-only; the caller checks permission and
 * branch access. {@code qty} on a line is the positive quantity that was taken out.
 */
public interface WriteOffs {

    record Line(UUID lineId, int lineNo, UUID batchId, UUID itemId, String itemName, String batchNo, LocalDate expiry, BigDecimal qty) {
    }

    record WriteOff(UUID id, String docNo, UUID branchId, String branchName, String reasonCode, String reasonLabel, LocalDate approvedOn, List<Line> lines) {
    }

    /** The newest approved adjustments with at least one line taking stock out, of the given reasons and branches; {@code like} (lower-case, escaped, may be null) narrows by number or note. */
    List<WriteOff> approved(UUID tenantId, Collection<String> reasons, Collection<UUID> branches, String like, int limit);

    Optional<WriteOff> find(UUID tenantId, UUID adjustmentId);
}
