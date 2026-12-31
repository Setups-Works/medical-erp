package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One page of the parties to pick from (API_GUIDELINES.md page envelope). */
@Schema(name = "PartyMergeCandidatePage")
public record PartyMergeCandidatePageResponse(List<Candidate> items, int page, int size, long totalItems,
        int totalPages) {

    @Schema(name = "PartyMergeCandidate")
    public record Candidate(UUID id, String code, String name, String gstin, String city, boolean active,
            long version) {
    }
}
