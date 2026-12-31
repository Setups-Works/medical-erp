package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HsnBranchOption")
public record HsnBranchOptionResponse(UUID id, UUID companyId, String name, String code, boolean headOffice) {
}
