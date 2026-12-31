package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanCase")
public record ChallanCaseResponse(int caseNo, String weightKg, String note, List<ChallanCaseLineResponse> lines) {
}
