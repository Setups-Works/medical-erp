package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BranchOption")
public record PurchaseBranchOptionResponse(UUID id, String name, String code, boolean headOffice) {
}
