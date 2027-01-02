package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Money as exact decimal strings ("98.5000"); a missing agreed or last rate is null. */
@Schema(name = "SupplierPrice")
public record SupplierPriceResponse(UUID itemId, String itemCode, String itemName, String agreedRate, Long version,
        Instant agreedUpdatedAt, String lastRate, LocalDate lastDate, String lastDocNo) {
}
