package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.sales.domain.SubStockistRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "SubStockistSettleRequest")
public record SubStockistSettleRequest(@NotNull LocalDate from, @NotNull LocalDate to,
        @Size(max = SubStockistRules.REFERENCE_MAX) String creditNoteNo, LocalDate creditNoteDate,
        @Size(max = SubStockistRules.NOTES_MAX) String notes) {
}
