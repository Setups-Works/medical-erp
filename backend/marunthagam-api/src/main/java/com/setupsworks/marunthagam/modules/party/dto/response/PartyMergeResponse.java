package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The surviving party (its new version is the ETag), the id merged away and what moved per kind of record. */
@Schema(name = "PartyMergeResult")
public record PartyMergeResponse(String kind, Survivor survivor, UUID mergedId, List<MovedRows> moved) {

    @Schema(name = "PartyMergeSurvivor")
    public record Survivor(UUID id, String code, String name, long version) {
    }

    @Schema(name = "PartyMergeMovedRows")
    public record MovedRows(String key, String label, int count) {
    }
}
