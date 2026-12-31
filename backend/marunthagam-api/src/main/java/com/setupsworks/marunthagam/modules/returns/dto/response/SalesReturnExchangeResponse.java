package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnExchangeCredit", description = "Only on a posted return settled by EXCHANGE. code pays the next bill (tender VOUCHER) and is shown only with returns.sales.manage.")
public record SalesReturnExchangeResponse(String code, String last4, String value, String balance, LocalDate expiresOn) {
}
