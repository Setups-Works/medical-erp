package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code branchId} null = works at every branch. */
@Schema(name = "PosPharmacist")
public record PosPharmacistResponse(UUID id, String name, String regNo, UUID branchId) {
}
