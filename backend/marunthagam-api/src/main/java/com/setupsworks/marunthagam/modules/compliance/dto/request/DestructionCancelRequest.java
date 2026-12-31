package com.setupsworks.marunthagam.modules.compliance.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionCancelRequest")
public record DestructionCancelRequest(String reason) {
}
