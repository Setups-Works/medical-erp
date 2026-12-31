package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code expectedRate} / {@code rateHsn}: what the HSN masters give on the supplier's invoice date (null if none). */
@Schema(name = "LineCheck")
public record LineCheckResponse(int lineNo, UUID itemId, String itemName, String hsn, String taxable, String gstRate,
        String expectedRate, String rateHsn, String cgst, String sgst, String igst, String lineTotal) {
}
