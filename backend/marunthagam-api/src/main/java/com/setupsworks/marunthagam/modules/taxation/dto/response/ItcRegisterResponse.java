package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ItcRegister")
public record ItcRegisterResponse(String period, List<GstCompanyResponse> companies, UUID companyId, List<ItcRowResponse> items,
        String available, String blocked) {
}
