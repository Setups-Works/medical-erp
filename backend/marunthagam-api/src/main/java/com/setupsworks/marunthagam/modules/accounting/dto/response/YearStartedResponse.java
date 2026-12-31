package com.setupsworks.marunthagam.modules.accounting.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "YearStarted")
public record YearStartedResponse(YearResponse year, int seriesCopied) {
}
