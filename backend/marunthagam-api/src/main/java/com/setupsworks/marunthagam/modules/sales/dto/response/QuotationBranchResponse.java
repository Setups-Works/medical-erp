package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "QuotationBranch")
public record QuotationBranchResponse(UUID id, String name) {
}
