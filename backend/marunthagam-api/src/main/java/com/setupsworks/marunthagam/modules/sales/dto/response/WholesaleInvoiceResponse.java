package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "WholesaleInvoice")
public record WholesaleInvoiceResponse(SalesInvoiceDetailResponse invoice, WholesaleDispatchResponse dispatch, List<WholesaleChargeResponse> charges, WholesaleEInvoiceResponse einvoice, CombinedBillResponse combined, boolean canDispatch) {
}
