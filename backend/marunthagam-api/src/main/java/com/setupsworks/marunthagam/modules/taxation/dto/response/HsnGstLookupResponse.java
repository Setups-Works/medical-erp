package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code yourRate} / {@code yourCess}: the business's rate for this exact HSN today, absent when it has none. */
@Schema(name = "HsnGstLookup")
public record HsnGstLookupResponse(String hsn, List<HsnGstSuggestionResponse> suggestions, String yourRate, String yourCess) {
}
