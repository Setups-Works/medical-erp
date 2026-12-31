package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReconciliationRow")
public record ReconciliationRowResponse(String status, String gstin, String supplier, String invoiceNo, String booksTax,
        String portalTax) {
}
