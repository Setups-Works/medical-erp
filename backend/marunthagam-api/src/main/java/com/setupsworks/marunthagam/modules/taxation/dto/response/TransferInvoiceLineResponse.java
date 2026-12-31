package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TransferInvoiceLine")
public record TransferInvoiceLineResponse(int lineNo, String itemName, String hsn, String batchNo, LocalDate expiry, String qty, String rate,
        String taxable, String gstRate, String cgst, String sgst, String igst) {
}
