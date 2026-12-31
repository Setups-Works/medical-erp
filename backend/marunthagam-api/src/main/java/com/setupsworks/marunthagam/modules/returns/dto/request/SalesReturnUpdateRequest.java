package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.List;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "SalesReturnUpdateRequest")
public record SalesReturnUpdateRequest(
        @NotNull @Size(min = 1, max = 30) @Schema(description = "A code from the reasons in /options")
        String reasonCode,
        @Size(max = SalesReturnRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<SalesReturnLineRequest> lines) {
}
