package com.setupsworks.marunthagam.modules.pricing.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

/** The manufacturer and the price list can't change. */
@Schema(name = "CompanyDiscountUpdateRequest")
public record UpdateCompanyDiscountRequest(@Size(max = 8) String discountPct,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFrom,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validTo, boolean active) {
}
