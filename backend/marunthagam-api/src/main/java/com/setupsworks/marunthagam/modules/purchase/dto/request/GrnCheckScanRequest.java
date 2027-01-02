package com.setupsworks.marunthagam.modules.purchase.dto.request;

import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "GrnCheckScanRequest")
public record GrnCheckScanRequest(
        @NotBlank @Size(max = 48) @Schema(description = "Barcode or item code, as the scanner reads it") String code,
        @NotBlank @Size(max = GrnCheckRules.BATCH_MAX) String batchNo,
        @NotBlank @Size(max = 20) @Schema(description = "Code of an active rack of the GRN's branch") String rackCode,
        @Pattern(regexp = GoodsReceiptRules.QTY_PATTERN, message = GoodsReceiptRules.QTY_MESSAGE)
        @Schema(description = "Decimal text; leave out for 1") String qty) {
}
