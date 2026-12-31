package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CombinedBillSection")
public record CombinedBillSectionResponse(String section, String label, int sign, List<CombinedBillDocumentResponse> documents, String taxable, String tax, String total) {
}
