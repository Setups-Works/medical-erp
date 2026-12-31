package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionOptions")
public record DestructionOptionsResponse(List<DestructionOptionResponse> reasons, List<DestructionOptionResponse> methods, int minWitnesses, int maxWitnesses) {
}
