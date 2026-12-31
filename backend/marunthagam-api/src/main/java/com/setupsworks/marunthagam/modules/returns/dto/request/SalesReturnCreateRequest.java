package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "SalesReturnCreateRequest")
public record SalesReturnCreateRequest(
        @NotNull @Schema(description = "A POSTED sales invoice; without one use /no-bill")
        UUID salesInvoiceId,
        @NotNull @Size(min = 1, max = 30) @Schema(description = "A code from the reasons in /options")
        String reasonCode,
        @Size(max = SalesReturnRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<SalesReturnLineRequest> lines) {
}
