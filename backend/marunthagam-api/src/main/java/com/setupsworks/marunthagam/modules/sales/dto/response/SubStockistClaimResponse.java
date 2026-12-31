package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockistClaim")
public record SubStockistClaimResponse(UUID id, String docNo, LocalDate docDate, String type, String status, String claimed, String creditNoteNo,
        String credited) {
}
