package com.setupsworks.marunthagam.modules.sales.dto.request;

import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "DispatchCheckScanRequest")
public record DispatchCheckScanRequest(
        @NotBlank @Size(max = 48) @Schema(description = "Barcode or item code, as the scanner reads it") String code,
        @NotBlank @Size(max = DispatchCheckRules.BATCH_MAX) String batchNo,
        @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.QTY_MESSAGE)
        @Schema(description = "Decimal text; leave out for 1") String qty) {
}
