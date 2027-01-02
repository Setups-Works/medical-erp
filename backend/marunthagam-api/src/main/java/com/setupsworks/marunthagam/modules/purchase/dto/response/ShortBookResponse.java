package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ShortBook")
public record ShortBookResponse(List<ShortBookEntryResponse> items) {
}
