package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "CashShiftCloseRequest")
public record CashShiftCloseRequest(List<CashShiftCountRequest> counts, @Size(max = 200) String note) {
}
