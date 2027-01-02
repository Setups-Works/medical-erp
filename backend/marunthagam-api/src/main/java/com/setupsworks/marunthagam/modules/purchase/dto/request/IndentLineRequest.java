package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentNewLine")
public record IndentLineRequest(UUID itemId, String qty) {
}
