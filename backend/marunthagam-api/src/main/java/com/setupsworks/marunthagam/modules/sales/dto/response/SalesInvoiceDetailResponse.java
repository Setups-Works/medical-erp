package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesInvoiceDetail")
public record SalesInvoiceDetailResponse(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName,
        UUID companyId, String companyName, String status, String saleType, SalesInvoiceCustomerResponse customer,
        String paymentMode, String printTemplate, boolean compositionScheme, boolean billOfSupply,
        String tcsPct, String tcsAmount, String tdsPct, String tdsAmount, String buyerDl, String sellerDl,
        UUID pharmacistId, String pharmacistName, String pharmacistRegNo, String pharmacistCouncilState,
        List<SalesInvoiceLineResponse> lines, SalesInvoiceDetailTotalsResponse totals, Instant postedAt, Instant cancelledAt,
        String cancelReason, String createdByName, long version, List<SalesInvoiceDetailActionResponse> actions,
        SalesInvoiceCounterResponse counter) {
}
