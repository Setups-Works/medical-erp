package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "JournalTemplate")
public record NarrationTemplateResponse(UUID id, String kind, String name, String text, boolean active, long version) {
}
