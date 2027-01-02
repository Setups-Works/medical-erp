package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "InboxRateChange")
public record InboxRateChangeResponse(UUID itemId, String itemName, String oldRate, String newRate) {
}
