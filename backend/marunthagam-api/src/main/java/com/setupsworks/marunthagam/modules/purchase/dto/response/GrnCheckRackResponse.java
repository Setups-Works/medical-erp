package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GrnCheckRack")
public record GrnCheckRackResponse(UUID id, String code, String name) {
}
