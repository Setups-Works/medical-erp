package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** How an invoice can be paid. {@code onAccount}: it is left on the customer's account, so the credit rules apply. */
@Schema(name = "InvoicePaymentMode")
public record InvoicePaymentModeResponse(String code, String label, boolean onAccount) {
}
