package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentSuggestion")
public record IndentSuggestionResponse(UUID itemId, String itemName, String onHand, String minQty, String maxQty, String alreadyAsked,
        String qty) {
}
