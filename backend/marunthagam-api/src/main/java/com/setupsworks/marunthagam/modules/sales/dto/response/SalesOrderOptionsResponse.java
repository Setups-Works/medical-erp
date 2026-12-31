package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the new-order screen needs: the branches the person may order for, the limits, the statuses. */
@Schema(name = "SalesOrderOptions")
public record SalesOrderOptionsResponse(List<SalesOrderBranchResponse> branches, int maxLines, int notesMaxLength, int reasonMaxLength,
        List<String> statuses, List<SalesOrderSourceResponse> sources) {
}
