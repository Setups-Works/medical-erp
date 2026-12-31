package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SchemeGiven")
public record SchemeGivenResponse(UUID manufacturerId, String manufacturerName, String freeQty, String value) {
}
