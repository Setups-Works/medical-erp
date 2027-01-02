package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentSendLine")
public record IndentSendLineRequest(UUID lineId, String qty) {
}
