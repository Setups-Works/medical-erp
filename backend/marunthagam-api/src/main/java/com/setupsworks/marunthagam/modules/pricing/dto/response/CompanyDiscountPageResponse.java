package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CompanyDiscountPage")
public record CompanyDiscountPageResponse(List<CompanyDiscountResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
