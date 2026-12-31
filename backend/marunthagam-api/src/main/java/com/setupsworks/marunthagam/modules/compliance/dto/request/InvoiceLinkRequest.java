package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(name = "InvoiceLinkRequest")
public record InvoiceLinkRequest(@NotNull(message = "Choose the sale to link.") UUID invoiceId) {
}
