package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code items}: the newest notices first, at most a page; dealing with one brings up the next. */
@Schema(name = "BannedDrugMatches")
public record BannedDrugMatchesResponse(boolean listLoaded, LocalDate listDate, int notices, long total,
        List<BannedDrugMatchResponse> items) {
}
