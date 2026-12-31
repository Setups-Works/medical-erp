package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ContraAvailable")
public record ContraAvailableResponse(UUID customerId, String customerName, UUID supplierId, String supplierName,
        LocalDate asOf, String receivable, String payable, String alreadySetOff, String available) {
}
