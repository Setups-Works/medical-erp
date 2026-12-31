package com.setupsworks.marunthagam.modules.returns.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteCancelRequest")
public record RateNoteCancelRequest(String reason) {
}
