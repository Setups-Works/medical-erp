package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OfferUsageReport")
public record OfferUsageResponse(LocalDate from, LocalDate to, List<Line> items, String totalDiscount) {

    @Schema(name = "OfferUsage")
    public record Line(UUID offerId, String name, String couponCode, long bills, long customers, String discount,
            String billTotal, LocalDate lastUsed) {
    }
}
