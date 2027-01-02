package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The same batch elsewhere. Quantities and money are decimal text with 4 decimals. */
@Schema(name = "SameBatch")
public record SameBatchResponse(UUID id, String branchName, String mrp, String qty, String status) {
}
