package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementReturnLine")
public record ReplacementReturnLineResponse(UUID returnLineId, UUID returnId, String returnNo, LocalDate returnDate, UUID branchId, UUID itemId, String itemName, String returned, String promised, String available) {
}
