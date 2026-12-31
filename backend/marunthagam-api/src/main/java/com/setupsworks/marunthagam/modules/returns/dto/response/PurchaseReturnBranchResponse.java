package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnBranch")
public record PurchaseReturnBranchResponse(UUID id, String name, String code, boolean headOffice) {
}
