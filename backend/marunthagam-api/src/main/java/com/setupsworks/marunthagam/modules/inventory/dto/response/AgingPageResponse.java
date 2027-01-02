package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "AgingPage")
public record AgingPageResponse(List<AgingRowResponse> items, List<AgingBucketResponse> buckets, String basis, LocalDate asOn, int page, int size, long totalItems, int totalPages) {
}
