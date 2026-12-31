package com.setupsworks.marunthagam.modules.returns.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What the books need when a sales credit note or a purchase debit note is posted or cancelled (ACC-04). The figures are the document's own snapshot, so the
 * voucher never reads another module's tables. {@code settleMode} is the credit note's settlement (REFUND is paid out in cash, EXCHANGE is owed as a credit for the next bill; the others stay with the customer's ledger).
 */
public final class ReturnNoteEvents {

    private ReturnNoteEvents() {
    }

    public record CreditNotePosted(UUID tenantId, UUID branchId, UUID noteId, String docNo, LocalDate date, UUID customerId, String customerName, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal cess, BigDecimal roundOff, BigDecimal grandTotal, String settleMode, boolean rateDifference) {
    }

    public record CreditNoteCancelled(UUID tenantId, UUID branchId, UUID noteId, String docNo, LocalDate on, boolean rateDifference) {
    }

    public record DebitNotePosted(UUID tenantId, UUID branchId, UUID noteId, String docNo, LocalDate date, UUID supplierId, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
            BigDecimal roundOff, BigDecimal grandTotal, boolean rateDifference, boolean inputCredit) {
    }

    public record DebitNoteCancelled(UUID tenantId, UUID branchId, UUID noteId, String docNo, LocalDate on, boolean rateDifference) {
    }
}
