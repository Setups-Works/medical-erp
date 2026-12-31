package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Part {@code no} of the copy: its medicines, and a hash that changes when any of them does. */
@Schema(name = "OfflinePart")
public record OfflinePartResponse(int no, String hash, List<OfflineItemResponse> items) {
}
