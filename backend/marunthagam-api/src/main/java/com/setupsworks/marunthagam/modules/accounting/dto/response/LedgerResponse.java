package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code supplier}: the ledger of a supplier or customer. */
@Schema(name = "LedgerView")
public record LedgerResponse(UUID id, String code, String name, String kind, boolean system, boolean supplier,
        BalanceResponse balance, String systemCode) {
}
