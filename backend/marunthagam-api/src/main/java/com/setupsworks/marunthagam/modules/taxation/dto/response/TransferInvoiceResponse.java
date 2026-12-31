package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TransferInvoice")
public record TransferInvoiceResponse(UUID id, UUID transferId, String transferNo, String docNo, LocalDate docDate, String status, String cancelReason,
        TransferInvoicePartyResponse from, TransferInvoicePartyResponse to, String placeOfSupply, boolean interState, List<TransferInvoiceLineResponse> lines, String taxableTotal,
        String cgstTotal, String sgstTotal, String igstTotal, String grandTotal, boolean canCancel) {
}
