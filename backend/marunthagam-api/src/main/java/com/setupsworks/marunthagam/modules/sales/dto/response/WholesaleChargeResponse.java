package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "WholesaleCharge")
public record WholesaleChargeResponse(String kind, String label, String amount, String gstRate, String gstAmount) {
}
