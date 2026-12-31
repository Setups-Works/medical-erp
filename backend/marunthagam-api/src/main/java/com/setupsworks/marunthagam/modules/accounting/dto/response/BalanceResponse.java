package com.setupsworks.marunthagam.modules.accounting.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code amount} is never negative; {@code side} is DR or CR (null when the balance is nil). */
@Schema(name = "Balance")
public record BalanceResponse(String amount, String side) {
}
