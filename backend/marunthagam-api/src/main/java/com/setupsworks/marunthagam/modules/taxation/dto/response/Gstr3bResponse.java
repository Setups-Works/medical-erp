package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Gstr3b")
public record Gstr3bResponse(String period, List<GstCompanyResponse> companies, UUID companyId, String gstin,
        List<Gstr3bRowResponse> rows, String outputTax, String inputCredit, String cashPayable) {
}
