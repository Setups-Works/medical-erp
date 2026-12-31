package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CompositionReturns")
public record CompositionReturnsResponse(String year, List<GstCompanyResponse> companies, UUID companyId, String gstin,
        boolean composition, List<CompositionQuarterResponse> quarters, List<Gstr3bRowResponse> annual,
        List<Gstr3bRowResponse> suppliers, LocalDate annualDue) {
}
