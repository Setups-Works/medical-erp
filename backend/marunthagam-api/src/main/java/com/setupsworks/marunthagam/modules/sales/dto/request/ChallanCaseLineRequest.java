package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanCaseLineInput")
public record ChallanCaseLineRequest(Integer lineNo, String qty) {
}
