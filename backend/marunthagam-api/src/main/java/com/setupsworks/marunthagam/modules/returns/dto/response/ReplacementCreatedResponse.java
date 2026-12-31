package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementCreatedResponse")
public record ReplacementCreatedResponse(ReplacementDetailResponse replacement, boolean replayed) {
}
