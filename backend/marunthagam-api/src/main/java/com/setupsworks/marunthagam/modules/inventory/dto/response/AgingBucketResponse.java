package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "AgingBucket")
public record AgingBucketResponse(int index, String label, String qty, String value, long batches) {
}
