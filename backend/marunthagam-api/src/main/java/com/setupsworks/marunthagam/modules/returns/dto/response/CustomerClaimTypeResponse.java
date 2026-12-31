package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CustomerClaimType")
public record CustomerClaimTypeResponse(String code, String label) {
}
