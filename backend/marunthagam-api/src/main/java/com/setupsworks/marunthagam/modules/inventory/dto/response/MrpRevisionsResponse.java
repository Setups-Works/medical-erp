package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "MrpRevisions")
public record MrpRevisionsResponse(List<MrpRevisionResponse> items) {
}
