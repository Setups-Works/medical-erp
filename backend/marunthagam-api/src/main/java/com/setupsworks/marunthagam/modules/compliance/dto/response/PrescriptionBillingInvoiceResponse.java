package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The sale a prescription is linked to; {@code docNo} is the sales record's own number. */
@Schema(name = "PrescriptionBillingInvoice")
public record PrescriptionBillingInvoiceResponse(UUID invoiceId, String docNo) {
}
