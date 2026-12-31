package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.SubStockistRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "SubStockistSaleRequest")
public record SubStockistSaleRequest(@NotNull LocalDate docDate, @NotBlank @Size(max = SubStockistRules.SOLD_TO_MAX) String soldTo,
        @Size(max = SubStockistRules.REFERENCE_MAX) String reference, @Size(max = SubStockistRules.NOTES_MAX) String notes,
        @NotEmpty @Size(max = SubStockistRules.MAX_LINES) List<@Valid @NotNull SubStockistSaleLineRequest> lines) {
}
