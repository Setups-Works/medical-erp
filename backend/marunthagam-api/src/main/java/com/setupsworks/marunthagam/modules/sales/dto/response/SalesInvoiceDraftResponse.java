package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A saved draft as the invoice form opens it. */
@Schema(name = "SalesInvoiceDraft")
public record SalesInvoiceDraftResponse(UUID id, UUID partyId, String partyName, UUID branchId, UUID pharmacistId, String saleType, String paymentMode,
        String printTemplate, boolean compositionScheme, String tcsPct, String tcsAmount, String tdsPct, String tdsAmount, List<SalesInvoiceDraftLineResponse> lines,
        List<SalesInvoiceDraftChargeResponse> charges, WholesaleDispatchResponse dispatch) {
}
