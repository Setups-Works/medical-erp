package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Gstr1")
public record Gstr1Response(String period, List<GstCompanyResponse> companies, UUID companyId, String gstin,
        List<GstSectionResponse> sections, List<String> issues) {
}
