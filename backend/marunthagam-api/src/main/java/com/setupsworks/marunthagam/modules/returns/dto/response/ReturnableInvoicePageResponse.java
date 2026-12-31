package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnableInvoicePage")
public record ReturnableInvoicePageResponse(List<ReturnableInvoiceResponse> items, int limit) {
}
