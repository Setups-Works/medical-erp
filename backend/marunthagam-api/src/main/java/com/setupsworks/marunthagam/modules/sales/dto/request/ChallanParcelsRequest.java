package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanParcelsRequest")
public record ChallanParcelsRequest(List<ChallanCaseRequest> cases) {
}
