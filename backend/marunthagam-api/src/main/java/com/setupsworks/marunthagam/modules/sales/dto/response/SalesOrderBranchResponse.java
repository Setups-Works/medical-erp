package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesOrderBranchOption")
public record SalesOrderBranchResponse(UUID id, String name, String code, boolean headOffice) {
}
