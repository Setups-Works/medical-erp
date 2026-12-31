package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OfflineItem")
public record OfflineItemResponse(UUID id, String code, String name, String genericName, String composition,
        String manufacturerName, String packLabel, String unitsPerPack, String hsnCode, String schedule,
        boolean discontinued, List<String> barcodes, List<String> salts, String maxDiscountPct, String gstRate,
        String cessRate, LocalDate rateValidTo, String blockReason, String reservedQty, List<OfflineBatchResponse> batches) {
}
