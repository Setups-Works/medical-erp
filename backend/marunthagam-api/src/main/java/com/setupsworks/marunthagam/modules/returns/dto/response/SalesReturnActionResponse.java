package com.setupsworks.marunthagam.modules.returns.dto.response;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnActionKey;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnAction")
public record SalesReturnActionResponse(SalesReturnActionKey key, boolean available, String reason) {
}
