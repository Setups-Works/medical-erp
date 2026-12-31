package com.setupsworks.marunthagam.modules.returns.dto.response;

import com.setupsworks.marunthagam.modules.returns.domain.CreditNoteActionKey;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesCreditNoteAction")
public record SalesCreditNoteActionResponse(CreditNoteActionKey key, boolean available, String reason) {
}
