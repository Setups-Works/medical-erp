package com.setupsworks.marunthagam.modules.sales.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a counter needs to take goods back while it is cut off (RET-01, POS-15). Implemented by {@code returns}, which
 * already depends on sales. Money and quantities are text.
 */
public interface ReturnableBills {

    /** {@code returnedQty}: already on a draft or posted return. {@code total}: what the customer paid for the whole line. */
    @Schema(name = "OfflineReturnLine")
    record Line(int lineNo, String itemName, String batchNo, String qty, String returnedQty, String total) {
    }

    /** {@code key}: what the bill was saved under, so a computer recognises one it made itself. */
    @Schema(name = "OfflineReturnBill")
    record Bill(UUID id, UUID key, String docNo, LocalDate docDate, String customerName, List<Line> lines) {
    }

    @Schema(name = "OfflineReturnReason")
    record Reason(String code, String label) {
    }

    /** {@code approvalAbove}: a refund above it needs a second person, so it can't be given offline; null when none does. */
    @Schema(name = "OfflineReturnRules")
    record Recent(List<Reason> reasons, String approvalAbove, List<Bill> bills) {
    }

    /**
     * The branch's newest posted counter bills since {@code since}, paid in full with money (a credit or voucher bill is
     * not refunded in cash). Empty when the person may not take sales returns.
     */
    Optional<Recent> recent(UUID branchId, LocalDate since, int limit);
}
