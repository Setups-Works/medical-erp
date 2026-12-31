package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "SalesOrderUpdateRequest")
public record SalesOrderUpdateRequest(
        @NotNull UUID customerId,
        @NotNull @Size(max = 20) @Schema(description = "A code of the order_source list (GET /options)") String source,
        @Schema(description = "Not before the order date") LocalDate expectedDate,
        @Size(max = SalesOrderRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<SalesOrderLineRequest> lines) {
}
