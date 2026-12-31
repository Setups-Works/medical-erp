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

/** Limits follow sales_order (V202612201200); the number of lines is configuration, checked in the service. */
@Schema(name = "SalesOrderCreateRequest")
public record SalesOrderCreateRequest(
        @NotNull UUID customerId,
        @Schema(description = "Leave out when you work at one branch only") UUID branchId,
        @NotNull @Size(max = 20) @Schema(description = "A code of the order_source list (GET /options)") String source,
        @Schema(description = "Not before today") LocalDate expectedDate,
        @Size(max = SalesOrderRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<SalesOrderLineRequest> lines) {
}
