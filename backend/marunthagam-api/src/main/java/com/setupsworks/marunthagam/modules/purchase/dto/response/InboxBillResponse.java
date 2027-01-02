package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "InboxBill")
public record InboxBillResponse(UUID id, String sender, String subject, Instant receivedAt, String fileName,
        boolean hasFile, UUID supplierId, String supplierName, String status, List<String> reasons,
        List<InboxRateChangeResponse> rateChanges, String invoiceNo, LocalDate invoiceDate, UUID purchaseInvoiceId,
        long version) {
}
