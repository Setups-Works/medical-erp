package com.setupsworks.marunthagam.modules.taxation.dto.response;

import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeStatus;

import io.swagger.v3.oas.annotations.media.Schema;

/** One HSN of a preview or a saved change. Amounts are decimal text (4 places); rates 2 places. */
@Schema(name = "RateChangeLine")
public record RateChangeLineResponse(String hsn, RateChangeStatus status, String oldRate, String oldCess,
        long medicineCount, long batchCount, String stockQty, String stockValue, long openOrderCount) {
}
