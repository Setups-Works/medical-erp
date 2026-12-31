package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

@Schema(name = "QuotationCreateRequest")
public record QuotationCreateRequest(UUID branchId, UUID partyId, @Size(max = 200) String customerName, @Size(max = 300) String notes, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validUntil,
        @Size(max = 10) String billDiscountPct, List<QuotationLineRequest> lines) {
}
