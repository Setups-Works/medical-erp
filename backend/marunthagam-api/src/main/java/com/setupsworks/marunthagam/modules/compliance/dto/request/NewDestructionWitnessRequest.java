package com.setupsworks.marunthagam.modules.compliance.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NewDestructionWitness")
public record NewDestructionWitnessRequest(String name, String designation) {
}
