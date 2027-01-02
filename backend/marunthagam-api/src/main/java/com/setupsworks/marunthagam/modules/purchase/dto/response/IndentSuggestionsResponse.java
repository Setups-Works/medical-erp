package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentSuggestions")
public record IndentSuggestionsResponse(UUID branchId, List<IndentSuggestionResponse> items, boolean cutShort) {
}
