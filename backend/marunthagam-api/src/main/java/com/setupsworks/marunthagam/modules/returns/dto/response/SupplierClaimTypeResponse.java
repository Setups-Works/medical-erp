package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierClaimType")
public record SupplierClaimTypeResponse(String code, String label) {
}
