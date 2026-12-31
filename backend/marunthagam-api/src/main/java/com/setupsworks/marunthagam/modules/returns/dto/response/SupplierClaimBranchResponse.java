package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierClaimBranch")
public record SupplierClaimBranchResponse(UUID id, String name, String code, boolean headOffice) {
}
