package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosLineView")
public record PosLineResponse(UUID itemId, UUID batchId, String itemName, String packLabel, String manufacturerName,
        String hsnCode, String schedule, String batchNo, LocalDate expiryDate, String qty, String looseQty,
        String mrp, String rate, String discountPct, String discount, String billDiscount, String taxable,
        String gstRate, String gst, String cess, String total, String offerDiscount) {
}
