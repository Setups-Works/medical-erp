package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Gstr9")
public record Gstr9Response(String year, List<GstCompanyResponse> companies, UUID companyId, String gstin,
        List<Gstr3bRowResponse> rows, List<Gstr9HsnResponse> hsn) {
}
