package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** The HSN dropdown of the medicine form. */
@Schema(name = "HsnChoices")
public record HsnChoicesResponse(List<Choice> items) {

    /** {@code description} is null for a code of the business's own; {@code rate} is null when it has no GST today. */
    @Schema(name = "HsnChoice")
    public record Choice(String code, String description, String rate, String cess) {
    }
}
