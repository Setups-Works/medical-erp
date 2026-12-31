package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code refundable} is what can go back without a credit note: money on no bill. {@code notes} (only on one payment)
 * are the credit notes of its bill that can still be paid out.
 */
@Schema(name = "OnlinePayment")
public record OnlinePaymentResponse(UUID id, UUID branchId, String branchName, String amount, String status,
        String paymentId, Instant askedAt, Instant paidAt, UUID invoiceId, String invoiceNo, String billed,
        String refunded, String refundable, List<Refund> refunds, List<Note> notes) {

    /** status: STARTING (no answer seen yet), PENDING, PROCESSED or FAILED. */
    @Schema(name = "OnlineRefund")
    public record Refund(UUID id, String amount, String status, String creditNoteNo, String reason,
            String providerRefundId, String failure, Instant createdAt) {
    }

    /** {@code left} is what may still be paid out online for this note. */
    @Schema(name = "OnlineRefundNote")
    public record Note(UUID id, String docNo, LocalDate date, String total, String left) {
    }
}
