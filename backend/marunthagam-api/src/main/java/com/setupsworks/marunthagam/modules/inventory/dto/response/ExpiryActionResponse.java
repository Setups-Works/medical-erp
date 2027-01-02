package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** A thing the page would offer; {@code available} is false while the module it needs is not built. */
@Schema(name = "ExpiryAction")
public record ExpiryActionResponse(String key, boolean available, String reason) {
}
