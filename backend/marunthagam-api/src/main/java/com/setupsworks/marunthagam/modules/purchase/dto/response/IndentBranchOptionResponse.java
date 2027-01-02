package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentBranchOption")
public record IndentBranchOptionResponse(UUID id, String name, String code, boolean headOffice) {
}
