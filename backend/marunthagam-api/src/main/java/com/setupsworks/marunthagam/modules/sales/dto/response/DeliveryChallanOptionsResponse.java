package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryChallanOptions")
public record DeliveryChallanOptionsResponse(List<DeliveryChallanBranchResponse> branches, int maxLines, int maxParcels, int notesMaxLength,
        int reasonMaxLength, List<String> statuses) {
}
