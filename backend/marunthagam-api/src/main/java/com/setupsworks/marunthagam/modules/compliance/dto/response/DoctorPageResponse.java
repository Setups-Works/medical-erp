package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "DoctorPage")
public record DoctorPageResponse(List<DoctorResponse> items, int page, int size, long totalItems, int totalPages) {
}
