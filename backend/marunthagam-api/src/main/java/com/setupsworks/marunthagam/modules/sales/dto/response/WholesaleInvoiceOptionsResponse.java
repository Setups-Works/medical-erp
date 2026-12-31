package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "WholesaleInvoiceOptions")
public record WholesaleInvoiceOptionsResponse(List<WholesaleChargeKindResponse> chargeKinds, String chargesGst, List<InvoicePaymentModeResponse> paymentModes) {
}
