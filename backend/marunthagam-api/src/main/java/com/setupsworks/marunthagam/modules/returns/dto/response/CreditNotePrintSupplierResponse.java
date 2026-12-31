package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CreditNotePrintSupplier")
public record CreditNotePrintSupplierResponse(String companyName, String tradeName, String gstin, String address, String phone) {
}
