package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementRow")
public record ReplacementRowResponse(UUID id, String docNo, LocalDate docDate, String customerName, String status, int lines, String qtyDue, String qtyReplaced, long ageDays, long version) {
}
