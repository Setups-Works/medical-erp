package com.setupsworks.marunthagam.modules.sales.dto.response;


import io.swagger.v3.oas.annotations.media.Schema;

/** An additional charge of a draft, before GST. */
@Schema(name = "SalesInvoiceDraftCharge")
public record SalesInvoiceDraftChargeResponse(String kind, String amount) {
}
