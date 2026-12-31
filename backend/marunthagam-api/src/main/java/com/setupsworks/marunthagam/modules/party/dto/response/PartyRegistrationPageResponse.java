package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code counts}: how many links per status, whatever the filter. */
@Schema(name = "PartyRegistrationPage")
public record PartyRegistrationPageResponse(List<PartyRegistrationSummaryResponse> items, Map<String, Long> counts,
        int page, int size, long totalItems, int totalPages) {
}
