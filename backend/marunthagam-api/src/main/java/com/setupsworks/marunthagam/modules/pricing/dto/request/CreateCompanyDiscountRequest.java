package com.setupsworks.marunthagam.modules.pricing.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

/** No {@code priceListId}: for every customer. No {@code validFrom}: from today. */
@Schema(name = "CompanyDiscountCreateRequest")
public record CreateCompanyDiscountRequest(UUID manufacturerId, UUID priceListId, @Size(max = 8) String discountPct,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFrom,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validTo) {
}
