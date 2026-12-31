package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Chart")
public record ChartResponse(List<LedgerGroupResponse> groups, List<ChartLedgerResponse> ledgers) {
}
