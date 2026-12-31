package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GstSummary")
public record GstSummaryResponse(List<GstCompanyResponse> companies, UUID companyId, String gstin, List<GstMonthResponse> months) {
}
