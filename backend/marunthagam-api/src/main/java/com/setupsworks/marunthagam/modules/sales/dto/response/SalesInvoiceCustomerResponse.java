package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesInvoiceDetailCustomer")
public record SalesInvoiceCustomerResponse(UUID partyId, String name, String gstin) {
}
