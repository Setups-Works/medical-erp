package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TransferInvoiceParty")
public record TransferInvoicePartyResponse(String name, String gstin, String address) {
}
