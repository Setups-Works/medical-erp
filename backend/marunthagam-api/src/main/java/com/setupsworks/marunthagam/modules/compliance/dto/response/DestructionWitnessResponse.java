package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionWitness")
public record DestructionWitnessResponse(String name, String designation) {
}
