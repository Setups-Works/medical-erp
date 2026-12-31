package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesInvoiceVerification")
public record SalesInvoiceVerificationResponse(String docNo, LocalDate docDate, String status, String net, String branchName,
        String companyName) {
}
