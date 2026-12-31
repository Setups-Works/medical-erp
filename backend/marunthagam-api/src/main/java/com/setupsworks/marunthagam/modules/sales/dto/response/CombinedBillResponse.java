package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CombinedBill")
public record CombinedBillResponse(List<CombinedBillSectionResponse> sections, String charges, String chargesGst, String other, String netPayable) {
}
