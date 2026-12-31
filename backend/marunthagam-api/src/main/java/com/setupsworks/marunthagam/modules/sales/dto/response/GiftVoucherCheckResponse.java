package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GiftVoucherCheck", description = "problem says why it can't pay a bill at this branch.")
public record GiftVoucherCheckResponse(String last4, String balance, LocalDate expiresOn, String problem) {
}
