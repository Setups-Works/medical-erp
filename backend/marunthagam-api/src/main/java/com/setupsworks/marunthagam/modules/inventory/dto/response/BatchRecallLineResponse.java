package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;

import io.swagger.v3.oas.annotations.media.Schema;

/** Quantities and money are decimal text with 4 decimals. */
@Schema(name = "RecallLine")
public record BatchRecallLineResponse(UUID id, String itemCode, String itemName, String branchName, String batchNo,
        LocalDate expiryDate, ExpiryState expiryState, String mrp, String qty, String status, String reason) {
}
