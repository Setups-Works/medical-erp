package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "GoodsReceiptLineRequest")
public record GoodsReceiptLineRequest(
        @NotNull UUID itemId,
        @NotNull @Size(min = 1, max = GoodsReceiptRules.BATCH_NO_MAX) String batchNo,
        @Schema(description = "Not after today") LocalDate mfgDate,
        @NotNull @Schema(description = "After mfgDate when that is given; a past date is recorded and flagged "
                + "expired") LocalDate expiryDate,
        @NotNull @Pattern(regexp = GoodsReceiptRules.MRP_PATTERN, message = GoodsReceiptRules.MRP_MESSAGE)
        @Schema(description = "Printed MRP, above 0, decimal text, e.g. \"125.5\"") String mrp,
        @NotNull @Pattern(regexp = GoodsReceiptRules.QTY_PATTERN, message = GoodsReceiptRules.QTY_MESSAGE)
        @Schema(description = "Decimal text, e.g. \"10\" or \"2.5\"") String receivedQty,
        @Pattern(regexp = GoodsReceiptRules.QTY_PATTERN, message = GoodsReceiptRules.QTY_MESSAGE)
        @Schema(description = "Free goods from the supplier; 0 when left out") String freeQty,
        @Pattern(regexp = GoodsReceiptRules.QTY_PATTERN, message = GoodsReceiptRules.QTY_MESSAGE)
        @Schema(description = "Quantity the supplier did not send; 0 when left out; not together with excessQty")
        String shortQty,
        @Pattern(regexp = GoodsReceiptRules.QTY_PATTERN, message = GoodsReceiptRules.QTY_MESSAGE)
        @Schema(description = "Quantity sent over what was agreed; 0 when left out; not together with shortQty")
        String excessQty,
        @Pattern(regexp = GoodsReceiptRules.QTY_PATTERN, message = GoodsReceiptRules.QTY_MESSAGE)
        @Schema(description = "Damaged pieces, part of receivedQty (at most receivedQty); 0 when left out")
        String damagedQty,
        @Size(max = GoodsReceiptRules.LINE_NOTES_MAX) String notes) {
}
