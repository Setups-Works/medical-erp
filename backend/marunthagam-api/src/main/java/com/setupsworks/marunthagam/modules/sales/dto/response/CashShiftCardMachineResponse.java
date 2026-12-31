package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code name} null: card payments with no machine chosen. */
@Schema(name = "CashShiftCardMachine")
public record CashShiftCardMachineResponse(String name, String amount) {
}
