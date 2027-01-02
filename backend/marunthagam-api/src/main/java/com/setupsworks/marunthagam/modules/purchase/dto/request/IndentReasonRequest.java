package com.setupsworks.marunthagam.modules.purchase.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentReasonRequest")
public record IndentReasonRequest(String reason) {
}
