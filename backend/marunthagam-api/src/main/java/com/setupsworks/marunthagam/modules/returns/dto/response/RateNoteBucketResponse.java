package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteBucket")
public record RateNoteBucketResponse(String gstRate, String taxable, String noted, String room) {
}
