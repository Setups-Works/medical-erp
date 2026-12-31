package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code partyLedgers}: how many suppliers' or customers' own ledgers sit in the group. */
@Schema(name = "GroupView")
public record LedgerGroupResponse(UUID id, String name, UUID parentId, String nature, boolean affectsGrossProfit,
        boolean system, int partyLedgers) {
}
