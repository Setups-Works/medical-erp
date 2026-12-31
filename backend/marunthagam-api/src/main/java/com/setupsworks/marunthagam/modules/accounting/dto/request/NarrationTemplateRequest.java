package com.setupsworks.marunthagam.modules.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

/** A null active keeps the template as it is. */
@Schema(name = "JournalTemplateRequest")
public record NarrationTemplateRequest(String kind, String name, String text, Boolean active) {
}
