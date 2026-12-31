package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code phone}: whom to send it to, as the order or rider has it. */
@Schema(name = "DeliveryLink")
public record DeliveryLinkResponse(String url, String phone) {
}
