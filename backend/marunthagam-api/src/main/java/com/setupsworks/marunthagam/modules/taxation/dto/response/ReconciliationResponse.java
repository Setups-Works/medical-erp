package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Reconciliation")
public record ReconciliationResponse(String period, List<GstCompanyResponse> companies, UUID companyId, boolean imported,
        long matched, long mismatched, long onlyPortal, long onlyBooks, List<ReconciliationRowResponse> items) {
}
