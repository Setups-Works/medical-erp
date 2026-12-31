package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnableInvoiceDetail")
public record ReturnableInvoiceDetailResponse(ReturnableInvoiceResponse invoice, List<ReturnableInvoiceLineResponse> lines) {
}
