package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanParcels")
public record ChallanParcelsResponse(UUID challanId, String docNo, LocalDate docDate, String status, String customerName, String orderNo, int parcels, long version, List<ChallanCaseResponse> cases, List<ChallanUnassignedResponse> unassigned) {
}
