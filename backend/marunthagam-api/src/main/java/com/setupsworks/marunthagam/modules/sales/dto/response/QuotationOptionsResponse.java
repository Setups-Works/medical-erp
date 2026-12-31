package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "QuotationOptions")
public record QuotationOptionsResponse(List<QuotationBranchResponse> branches, List<String> statuses, int defaultValidityDays, int maxValidityDays, int maxLines, int notesMaxLength, int reasonMaxLength, boolean canManage) {
}
