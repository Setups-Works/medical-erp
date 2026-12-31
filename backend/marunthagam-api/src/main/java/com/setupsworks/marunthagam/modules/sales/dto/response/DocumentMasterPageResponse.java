package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "DocumentMasterPage")
public record DocumentMasterPageResponse(List<DocumentMasterResponse> items, int page, int size, long totalItems, int totalPages) {
}
