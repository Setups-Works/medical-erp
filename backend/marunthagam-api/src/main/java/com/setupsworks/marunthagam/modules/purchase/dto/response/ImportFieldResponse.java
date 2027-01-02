package com.setupsworks.marunthagam.modules.purchase.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** A field a bill line can carry. The keys are part of the screen's and the database's contract. */
@Schema(name = "ImportField")
public record ImportFieldResponse(String key, String label, boolean required) {
}
