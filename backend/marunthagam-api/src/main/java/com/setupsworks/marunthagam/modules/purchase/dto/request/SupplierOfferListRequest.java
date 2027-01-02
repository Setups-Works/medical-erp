package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.modules.purchase.domain.SupplierOfferRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

@Schema(name = "SupplierOfferListRequest", description = "validTo left out: the prices count for validDays from asOf")
public record SupplierOfferListRequest(@NotNull LocalDate asOf, LocalDate validTo, @Size(max = SupplierOfferRules.FILE_MAX) String fileName,
        @Size(max = 20) Map<String, @Size(max = 100) String> columns, @NotEmpty List<@Valid @NotNull SupplierOfferLineRequest> lines) {
}
