package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the screen may offer on a bill and why not. A held bill is resumed at the counter (POS billing, Recall). */
@Schema(name = "HeldBillAction")
public record HeldBillActionResponse(String key, boolean available, String reason) {
}
