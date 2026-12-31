package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RcmSupply")
public record RcmSupplyResponse(UUID id, String docNo, LocalDate docDate, String supplierName, String supplierGstin,
        String description, String hsnSac, String taxable, String gstRate, String cgst, String sgst, String igst,
        String status, String cancelReason) {
}
