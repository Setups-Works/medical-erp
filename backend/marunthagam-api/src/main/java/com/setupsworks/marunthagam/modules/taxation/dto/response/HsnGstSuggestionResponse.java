package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Suggestion")
public record HsnGstSuggestionResponse(String hsn, String appliesTo, String rate, String cgst, String sgst, String igst,
        LocalDate effectiveFrom) {
}
