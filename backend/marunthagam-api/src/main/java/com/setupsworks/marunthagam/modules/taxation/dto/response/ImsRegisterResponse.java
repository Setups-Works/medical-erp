package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ImsRegister")
public record ImsRegisterResponse(String period, List<GstCompanyResponse> companies, UUID companyId, List<ImsRowResponse> items) {
}
