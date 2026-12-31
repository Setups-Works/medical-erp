package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RcmRegister")
public record RcmRegisterResponse(String period, List<GstCompanyResponse> companies, UUID companyId, List<RcmBranchResponse> branches,
        List<RcmSupplyResponse> items, String taxable, String tax) {
}
