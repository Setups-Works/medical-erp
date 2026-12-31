package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanCaseInput")
public record ChallanCaseRequest(String weightKg, String note, List<ChallanCaseLineRequest> lines) {
}
