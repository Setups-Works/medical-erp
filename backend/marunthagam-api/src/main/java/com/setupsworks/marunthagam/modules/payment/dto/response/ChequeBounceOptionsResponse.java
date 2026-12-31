package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeBounceOptions")
public record ChequeBounceOptionsResponse(List<Reason> reasons, boolean chargeEnabled, int flagAfter) {

    @Schema(name = "ReasonOption")
    public record Reason(String code, String label) {
    }
}
