package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GiftVoucherReminder", description = "Never the code: the customer shows it.")
public record GiftVoucherReminderResponse(String last4, String balance, LocalDate expiresOn) {
}
