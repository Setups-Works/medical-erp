package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "InboxReviewRequest")
public record InboxReviewRequest(@NotNull(message = "Choose a supplier.") UUID supplierId,
        @Size(max = 40) String invoiceNo, LocalDate invoiceDate) {
}
